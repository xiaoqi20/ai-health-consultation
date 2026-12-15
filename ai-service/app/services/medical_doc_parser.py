"""
病历与检验资料多模态解析引擎（支持路径安全校验、PDF 逐页分流、VLM 结构化抽取、参考区间交叉复核与 PII 脱敏）

@author xiaoqi
@date 2026-12-15
"""

import asyncio
from dataclasses import dataclass, field
import io
from pathlib import Path
import re
from typing import Any

from PIL import Image, ImageOps
import pypdfium2 as pdfium
from pypdf import PdfReader

from app.core.config import Settings
from app.core.logging import get_logger
from app.schemas.document import (
    DocumentContentCategory,
    DocumentFileInput,
    DocumentParseRequest,
    DocumentParseResponse,
    DocumentQualityLevel,
    LabItem,
    LabItemFlag,
)
from app.services.vlm_client import VlmClientService

# 文档解析引擎日志记录器（严格禁止输出任何解析原文或敏感医疗数值）
logger = get_logger(__name__)

# 允许处理的单张图像最大像素总数（防止畸形大图或解压炸弹导致内存溢出）
MAX_IMAGE_PIXELS = 25_000_000
Image.MAX_IMAGE_PIXELS = MAX_IMAGE_PIXELS

# 视觉模型输入图像的长边像素上限
MAX_IMAGE_LONG_EDGE = 1536

# 持久化格式化摘要文本最大字符数限制
MAX_FORMATTED_TEXT_LEN = 8000

# 原始医学影像安全护栏固定拦截提示语
RAW_IMAGE_GUARDRAIL_REASON = (
    "检测到原始医学影像胶片或波形图（如 CT/MRI/X 光/超声/心电图等），"
    "系统暂不支持对原始影像进行临床读片判断，请上传医院出具的文字检查报告单或携带原片面诊。"
)

# 模糊无法确认字段的标准占位符
UNCERTAIN_PLACEHOLDER = "[模糊待核对]"

# PII 脱敏正则：18 位身份证号、11 位手机号与常见个人标识字段
_ID_CARD_RE = re.compile(r"(?<!\d)([1-9]\d{2})\d{13}(\d[\dXx])(?!\d)")
_PHONE_RE = re.compile(r"(?<!\d)(1[3-9]\d)\d{4}(\d{4})(?!\d)")
_SINGLE_TOKEN_PII_RE = re.compile(
    r"((?:身份证号?|手机号?|联系电话|住院号|门诊号|病案号|就诊卡号|医保卡号)\s*(?:[：:]\s*|\s+))([^\s，,;；|]+)"
)
_NAME_PII_RE = re.compile(r"((?:患者)?姓名\s*[：:]\s*)([^\s，,;；|]+)")
_ADDRESS_PII_RE = re.compile(
    r"((?:家庭住址|联系地址|详细地址|住址)\s*(?:[：:]\s*|\s+))([^\n，,;；]+)"
)

# 检验值与参考区间解析正则
_TRAIL_FLAG_RE = re.compile(r"[↑↓*]+$")
_SCALAR_VALUE_RE = re.compile(r"^([+-]?\d+(?:\.\d+)?)(?:\s*[a-zA-Z%μµ℃°/\u4e00-\u9fa5()^·]+)?$")
_DOUBLE_RANGE_RE = re.compile(
    r"^\s*([+-]?\d+(?:\.\d+)?)\s*(?:-|~|～|—|–|to)\s*([+-]?\d+(?:\.\d+)?)"
    r"(?:\s*[a-zA-Z%μµ℃°/\u4e00-\u9fa5()^·]+)?\s*$",
    re.IGNORECASE,
)
_UPPER_RANGE_RE = re.compile(r"^\s*(<=|≤|<)\s*([+-]?\d+(?:\.\d+)?)")
_LOWER_RANGE_RE = re.compile(r"^\s*(>=|≥|>)\s*([+-]?\d+(?:\.\d+)?)")

# 有效类别与清晰度集合
_VALID_CATEGORIES: set[str] = {
    "LAB_REPORT",
    "EXAM_TEXT_REPORT",
    "MEDICAL_RECORD",
    "PRESCRIPTION",
    "RAW_MEDICAL_IMAGE",
    "NON_MEDICAL",
    "UNKNOWN",
}
_VALID_QUALITIES: set[str] = {"GOOD", "BLURRY", "PARTIAL_OCCLUDED", "HANDWRITTEN", "UNKNOWN"}
_VALID_FLAGS: set[str] = {"HIGH", "LOW", "NORMAL", "UNKNOWN"}

# 质量等级优先级（最差优先保留提示）
_QUALITY_SEVERITY: dict[str, int] = {
    "UNKNOWN": 0,
    "GOOD": 1,
    "HANDWRITTEN": 2,
    "PARTIAL_OCCLUDED": 3,
    "BLURRY": 4,
}

# 中文展示标签映射
_CATEGORY_LABELS: dict[str, str] = {
    "LAB_REPORT": "检验报告单",
    "EXAM_TEXT_REPORT": "文字检查报告单",
    "MEDICAL_RECORD": "门诊/住院病历",
    "PRESCRIPTION": "处方单",
    "RAW_MEDICAL_IMAGE": "原始医学影像（已安全拦截）",
    "NON_MEDICAL": "非医疗文档",
    "UNKNOWN": "医疗参考资料",
}
_QUALITY_LABELS: dict[str, str] = {
    "GOOD": "清晰",
    "BLURRY": "部分模糊/反光",
    "PARTIAL_OCCLUDED": "局部遮挡",
    "HANDWRITTEN": "含手写内容",
    "UNKNOWN": "常规",
}
_FLAG_LABELS: dict[str, str] = {
    "HIGH": "偏高",
    "LOW": "偏低",
    "NORMAL": "正常",
    "UNKNOWN": "待结合参考值",
}


@dataclass(slots=True)
class _VisionCandidate:
    """
    待送入多模态视觉模型的单页或单图任务载体

    @param file_name 来源文件名
    @param file_path 规范化后的本地文件路径
    @param page_no 来源页码（从 1 开始）
    @param is_pdf 是否来源于 PDF 渲染页
    @param zero_based_pdf_index PDF 内部 0 基页码索引
    @param fallback_text 若页内含少量底层文本时的保底摘录
    @author xiaoqi
    @date 2026-12-15
    """

    file_name: str
    file_path: Path
    page_no: int
    is_pdf: bool
    zero_based_pdf_index: int = 0
    fallback_text: str = ""


@dataclass(slots=True)
class _ParseAccumulator:
    """
    多文件多页解析过程中的中间状态聚合容器

    @author xiaoqi
    @date 2026-12-15
    """

    total_pages: int = 0
    text_parsed_pages: int = 0
    vlm_parsed_pages: int = 0
    vlm_skipped_limit_pages: int = 0
    vlm_unready_pages: int = 0
    content_category: DocumentContentCategory = "UNKNOWN"
    quality_level: DocumentQualityLevel = "UNKNOWN"
    exam_date: str = ""
    lab_items: list[LabItem] = field(default_factory=list)
    summaries: list[str] = field(default_factory=list)
    text_sections: list[tuple[str, str]] = field(default_factory=list)
    warnings: list[str] = field(default_factory=list)
    degraded: bool = False
    used_vlm: bool = False
    guardrail_blocked: bool = False
    guardrail_reason: str = ""


def redact_medical_pii(text: str | None) -> str:
    """
    对医疗文档文本中的身份证号、手机号、住院号与住址等敏感身份信息执行掩码脱敏

    @param text 原始提取或输入的文本
    @return 脱敏后的安全文本
    @author xiaoqi
    @date 2026-12-15
    """
    if not text:
        return ""
    masked = _ID_CARD_RE.sub(r"\1*************\2", text)
    masked = _PHONE_RE.sub(r"\1****\2", masked)
    masked = _SINGLE_TOKEN_PII_RE.sub(r"\1[已脱敏]", masked)
    masked = _NAME_PII_RE.sub(r"\1[已脱敏]", masked)
    masked = _ADDRESS_PII_RE.sub(r"\1[已脱敏]", masked)
    return masked


def preprocess_pil_image_to_jpeg(
    image: Image.Image,
    *,
    max_long_edge: int = MAX_IMAGE_LONG_EDGE,
    max_pixels: int = MAX_IMAGE_PIXELS,
) -> bytes:
    """
    对图像执行像素上限防爆检查、EXIF 自动旋正、RGB 白底合成与等比缩放后编码为 JPEG 字节

    @param image 已加载的 Pillow 图像对象
    @param max_long_edge 允许输出的最大长边像素
    @param max_pixels 允许处理的原始像素总数上限
    @return 规范化后的 JPEG 二进制字节
    @author xiaoqi
    @date 2026-12-15
    """
    width, height = image.size
    if width <= 0 or height <= 0:
        raise ValueError("图像尺寸无效，无法解析")
    if width * height > max_pixels:
        raise ValueError(f"图像分辨率过高（{width}x{height}），超过安全解析上限")

    # 1、校正手机拍照常见 EXIF 方向旋转标记
    oriented = ImageOps.exif_transpose(image)

    # 2、若包含透明通道则合成纯白背景，避免黑底遮蔽黑色印刷字
    if oriented.mode in {"RGBA", "LA", "PA"} or (
        oriented.mode == "P" and "transparency" in oriented.info
    ):
        rgba = oriented.convert("RGBA")
        canvas = Image.new("RGB", rgba.size, (255, 255, 255))
        canvas.paste(rgba, mask=rgba.split()[-1])
        rgb_image = canvas
    elif oriented.mode != "RGB":
        rgb_image = oriented.convert("RGB")
    else:
        rgb_image = oriented

    # 3、长边超过上限时等比缩小，兼顾化验单文字可读性与网络传输成本
    cur_w, cur_h = rgb_image.size
    long_edge = max(cur_w, cur_h)
    if long_edge > max_long_edge:
        ratio = max_long_edge / float(long_edge)
        new_size = (max(1, int(round(cur_w * ratio))), max(1, int(round(cur_h * ratio))))
        rgb_image = rgb_image.resize(new_size, Image.Resampling.LANCZOS)

    out = io.BytesIO()
    rgb_image.save(out, format="JPEG", quality=85, optimize=True)
    return out.getvalue()


def preprocess_image_bytes_to_jpeg(raw_bytes: bytes) -> bytes:
    """
    从原始图片字节读取并完成安全校验与 JPEG 标准化压缩

    @param raw_bytes 原始 JPG/PNG 文件字节
    @return 规范化后的 JPEG 二进制字节
    @author xiaoqi
    @date 2026-12-15
    """
    try:
        with Image.open(io.BytesIO(raw_bytes)) as img:
            img.load()
            return preprocess_pil_image_to_jpeg(img)
    except Image.DecompressionBombError as exc:
        raise ValueError("图像像素超过安全上限，请压缩后重试") from exc


def render_pdf_page_to_jpeg(
    pdf_doc: pdfium.PdfDocument,
    zero_based_index: int,
    *,
    scale: float = 2.0,
) -> bytes:
    """
    使用 pypdfium2 将单页 PDF 渲染为标准化 JPEG 图像字节，并及时释放底层句柄

    @param pdf_doc 已打开的 pypdfium2 文档句柄
    @param zero_based_index 从 0 开始的 PDF 页索引
    @param scale 渲染缩放倍率（2.0 约对应 144 DPI）
    @return 规范化后的 JPEG 二进制字节
    @author xiaoqi
    @date 2026-12-15
    """
    page = pdf_doc[zero_based_index]
    bitmap = None
    pil_image = None
    try:
        bitmap = page.render(scale=scale)
        pil_image = bitmap.to_pil()
        return preprocess_pil_image_to_jpeg(pil_image)
    finally:
        if pil_image is not None:
            pil_image.close()
        if bitmap is not None:
            bitmap.close()
        page.close()


def verify_lab_item_against_ref_range(item: LabItem) -> LabItem:
    """
    使用确定性数学规则对单条结构化检验指标的数值与参考区间进行交叉复核

    @param item 待复核的检验指标对象
    @return 补充复核结论与核对标记后的检验指标对象
    @author xiaoqi
    @date 2026-12-15
    """
    if item.uncertain or UNCERTAIN_PLACEHOLDER in item.value or UNCERTAIN_PLACEHOLDER in item.name:
        return item
    if not item.ref_range.strip():
        return item

    cleaned_val = _TRAIL_FLAG_RE.sub("", item.value.strip()).strip()
    if not cleaned_val:
        return item
    val_match = _SCALAR_VALUE_RE.match(cleaned_val)
    if not val_match:
        return item

    try:
        numeric_value = float(val_match.group(1))
    except ValueError:
        return item

    computed_flag = _evaluate_numeric_against_ref_range(numeric_value, item.ref_range.strip())
    if computed_flag is None:
        return item

    if item.flag == "UNKNOWN":
        return item.model_copy(update={"flag": computed_flag})

    if item.flag != computed_flag:
        expected_cn = _FLAG_LABELS.get(computed_flag, computed_flag)
        return item.model_copy(
            update={
                "needs_review": True,
                "review_note": f"数值与参考区间复核不一致（系统复核为{expected_cn}），请核对纸质原件",
            }
        )
    return item


def _evaluate_numeric_against_ref_range(numeric_value: float, ref_range: str) -> LabItemFlag | None:
    """
    解析常见双边或单边参考区间并计算确定性高低判定标记

    @param numeric_value 解析出的指标浮点数值
    @param ref_range 原始参考区间文本
    @return 计算得到的 HIGH / LOW / NORMAL 标记，无法解析时返回 None
    @author xiaoqi
    @date 2026-12-15
    """
    double_match = _DOUBLE_RANGE_RE.match(ref_range)
    if double_match:
        low = float(double_match.group(1))
        high = float(double_match.group(2))
        if low > high:
            return None
        if numeric_value < low:
            return "LOW"
        if numeric_value > high:
            return "HIGH"
        return "NORMAL"

    upper_match = _UPPER_RANGE_RE.match(ref_range)
    if upper_match:
        op, bound_str = upper_match.group(1), upper_match.group(2)
        bound = float(bound_str)
        if op == "<":
            return "NORMAL" if numeric_value < bound else "HIGH"
        return "NORMAL" if numeric_value <= bound else "HIGH"

    lower_match = _LOWER_RANGE_RE.match(ref_range)
    if lower_match:
        op, bound_str = lower_match.group(1), lower_match.group(2)
        bound = float(bound_str)
        if op == ">":
            return "NORMAL" if numeric_value > bound else "LOW"
        return "NORMAL" if numeric_value >= bound else "LOW"

    return None


def format_parsed_document_text(response: DocumentParseResponse) -> str:
    """
    将多模态解析结果拼装为可读、脱敏且适合持久化与问诊提示词消费的结构化文本

    @param response 文档解析结构化响应
    @return 长度受控的可读摘要文本
    @author xiaoqi
    @date 2026-12-15
    """
    if response.guardrail_blocked:
        return f"【安全提示】{response.guardrail_reason}"

    lines: list[str] = []
    cat_label = _CATEGORY_LABELS.get(response.content_category, "医疗参考资料")
    date_part = response.exam_date or "未标注日期"
    lines.append(f"【文档类型】{cat_label} | 检查日期：{date_part}")

    quality_label = _QUALITY_LABELS.get(response.quality_level, "常规")
    if response.page_coverage:
        lines.append(f"【解析情况】清晰度：{quality_label} | {response.page_coverage}")

    for warning in response.warnings[:4]:
        if warning.strip():
            lines.append(f"【提醒】{warning.strip()}")

    if response.summary_text:
        lines.append(f"【内容概览】{response.summary_text}")

    if response.lab_items:
        lines.append("【检验指标摘录】")
        for item in response.lab_items[:40]:
            flag_cn = _FLAG_LABELS.get(item.flag, "待核对")
            unit_part = f" {item.unit}" if item.unit else ""
            ref_part = f"（参考：{item.ref_range}）" if item.ref_range else ""
            tags: list[str] = []
            if item.uncertain or UNCERTAIN_PLACEHOLDER in item.value:
                tags.append("模糊待核对")
            if item.needs_review:
                tags.append(f"需核对原件：{item.review_note or '请以纸质报告为准'}")
            tag_str = f" [{'；'.join(tags)}]" if tags else ""
            lines.append(
                f"- {item.name}：{item.value}{unit_part}{ref_part} [{flag_cn} · 第{item.page}页]{tag_str}"
            )

    if response.summary_text != response.formatted_text and response.formatted_text:
        lines.append(response.formatted_text)

    merged = redact_medical_pii("\n".join(part for part in lines if part.strip())).strip()
    if len(merged) > MAX_FORMATTED_TEXT_LEN:
        return merged[: MAX_FORMATTED_TEXT_LEN - 20].rstrip() + "\n...(内容过长已截断，请查看原件)"
    return merged


class MedicalDocumentParser:
    """
    统一医疗附件与资料解析服务，协调 PDF 逐页分流、图像预处理、VLM 抽取、复核与脱敏

    @author xiaoqi
    @date 2026-12-15
    """

    def __init__(self, settings: Settings, vlm_client: VlmClientService) -> None:
        """
        构造医疗文档解析服务实例

        @param settings 全局运行时配置
        @param vlm_client 多模态视觉大模型客户端
        @author xiaoqi
        @date 2026-12-15
        """
        self._settings = settings
        self._vlm_client = vlm_client

    def resolve_safe_file(self, raw_path: str) -> Path:
        """
        校验并解析本机受控上传根目录白名单内的文件绝对路径，严防路径穿越越权读取

        @param raw_path 待访问的本地文件路径
        @return 校验通过的规范化文件 Path
        @author xiaoqi
        @date 2026-12-15
        """
        cleaned = (raw_path or "").strip()
        if not cleaned:
            raise ValueError("文件路径不能为空")
        upload_root = self._settings.resolved_upload_root
        candidate = Path(cleaned).expanduser().resolve()
        if not candidate.is_relative_to(upload_root):
            raise PermissionError("非法的文件访问路径：超出允许读取的上传目录白名单")
        if not candidate.exists() or not candidate.is_file():
            raise FileNotFoundError(f"待解析医疗文件不存在: {candidate.name}")
        return candidate

    async def parse_documents(self, request: DocumentParseRequest) -> DocumentParseResponse:
        """
        批量解析一组关联附件（支持混排 JPG/PNG 与纯文本/扫描/混合 PDF）并返回脱敏汇总结果

        @param request 文档解析内部请求参数
        @return 结构化解析响应（含安全护栏状态、页码覆盖率与脱敏文本）
        @author xiaoqi
        @date 2026-12-15
        """
        acc = _ParseAccumulator(exam_date=(request.visit_date or "").strip())
        candidates: list[_VisionCandidate] = []
        max_vlm_pages = request.max_vlm_pages or self._settings.vlm_max_pages_per_doc

        # 1、逐文件安全检视并分流：文本 PDF 页零成本直抽，图片与扫描/混合 PDF 页进入视觉候选队列
        for file_input in request.files:
            try:
                safe_path = self.resolve_safe_file(file_input.file_path)
            except PermissionError as exc:
                logger.warning(
                    "拦截越权路径文档解析请求: userId=%s file=%s",
                    request.user_id,
                    file_input.file_name,
                )
                return DocumentParseResponse(
                    status="FAILED",
                    warnings=[str(exc)],
                    formatted_text=str(exc),
                    provider="guardrail",
                    degraded=True,
                )
            except Exception as exc:
                acc.warnings.append(f"附件《{file_input.file_name}》无法读取：{exc}")
                continue

            if self._is_pdf_file(file_input, safe_path):
                await asyncio.to_thread(
                    self._inspect_pdf_file,
                    file_input,
                    safe_path,
                    acc,
                    candidates,
                )
            else:
                acc.total_pages += 1
                candidates.append(
                    _VisionCandidate(
                        file_name=file_input.file_name,
                        file_path=safe_path,
                        page_no=1,
                        is_pdf=False,
                    )
                )

        # 2、处理视觉解析候选页，严格遵守页数预算与未启用 VLM 的安全降级策略
        await self._process_vision_candidates(
            candidates=candidates,
            max_vlm_pages=max_vlm_pages,
            request=request,
            acc=acc,
        )

        # 3、若触发原始医学影像安全护栏，立即返回阻塞提示且绝不输出读片结果
        if acc.guardrail_blocked:
            blocked_resp = DocumentParseResponse(
                status="BLOCKED",
                content_category="RAW_MEDICAL_IMAGE",
                quality_level=acc.quality_level,
                exam_date=acc.exam_date,
                total_pages=acc.total_pages,
                parsed_pages=acc.text_parsed_pages + acc.vlm_parsed_pages,
                page_coverage=self._build_page_coverage(acc),
                lab_items=[],
                summary_text="",
                guardrail_blocked=True,
                guardrail_reason=acc.guardrail_reason,
                warnings=self._dedup_list(acc.warnings),
                provider=self._resolve_provider_tag(acc),
                degraded=acc.degraded,
            )
            blocked_resp.formatted_text = format_parsed_document_text(blocked_resp)
            logger.info(
                "文档解析触发原始影像护栏: userId=%s docId=%s totalPages=%d",
                request.user_id,
                request.doc_id,
                blocked_resp.total_pages,
            )
            return blocked_resp

        # 4、对所有已提取内容执行最终汇总、脱敏与覆盖率说明构建
        parsed_pages = acc.text_parsed_pages + acc.vlm_parsed_pages
        page_coverage = self._build_page_coverage(acc)
        raw_excerpt = "\n\n".join(
            f"【{section_title}】\n{section_body}" for section_title, section_body in acc.text_sections
        )
        summary_text = redact_medical_pii("；".join(self._dedup_list(acc.summaries)))

        status: str = "SUCCESS"
        if acc.total_pages == 0 or (parsed_pages == 0 and not acc.degraded):
            status = "FAILED"

        resp = DocumentParseResponse(
            status=status,  # type: ignore[arg-type]
            content_category=acc.content_category,
            quality_level=acc.quality_level,
            exam_date=acc.exam_date,
            total_pages=acc.total_pages,
            parsed_pages=parsed_pages,
            page_coverage=page_coverage,
            lab_items=acc.lab_items,
            summary_text=summary_text,
            formatted_text=redact_medical_pii(raw_excerpt),
            guardrail_blocked=False,
            guardrail_reason="",
            warnings=self._dedup_list(acc.warnings),
            provider=self._resolve_provider_tag(acc),
            degraded=acc.degraded,
        )
        resp.formatted_text = format_parsed_document_text(resp)

        logger.info(
            "文档解析完成: userId=%s docId=%s status=%s totalPages=%d parsedPages=%d items=%d provider=%s degraded=%s",
            request.user_id,
            request.doc_id,
            resp.status,
            resp.total_pages,
            resp.parsed_pages,
            len(resp.lab_items),
            resp.provider,
            resp.degraded,
        )
        return resp

    def _inspect_pdf_file(
        self,
        file_input: DocumentFileInput,
        safe_path: Path,
        acc: _ParseAccumulator,
        candidates: list[_VisionCandidate],
    ) -> None:
        """
        逐页探测 PDF 文件：纯文本层页零成本直抽，空白/低字数扫描页或混合含图页进入视觉队列

        @param file_input 附件元信息
        @param safe_path 受控本地路径
        @param acc 解析状态聚合器
        @param candidates 待视觉解析页面队列
        @author xiaoqi
        @date 2026-12-15
        """
        try:
            reader = PdfReader(str(safe_path))
            if reader.is_encrypted:
                try:
                    decrypt_res = reader.decrypt("")
                    if not decrypt_res:
                        acc.warnings.append(f"PDF《{file_input.file_name}》受密码保护，无法自动解析")
                        return
                except Exception:
                    acc.warnings.append(f"PDF《{file_input.file_name}》已加密，无法自动解析")
                    return

            pages = reader.pages
            acc.total_pages += len(pages)
            for idx, page in enumerate(pages, start=1):
                raw_text = (page.extract_text() or "").strip()
                non_ws_len = len(re.sub(r"\s+", "", raw_text))
                has_images = False
                try:
                    has_images = len(page.images) > 0
                except Exception:
                    has_images = False

                # 文本充沛（>=120 字）或 >=30 字且无嵌入扫描图时，直接走零成本文本抽取
                if non_ws_len >= 120 or (non_ws_len >= 30 and not has_images):
                    cleaned = redact_medical_pii(self._normalize_multiline(raw_text))
                    if cleaned:
                        acc.text_sections.append((f"{file_input.file_name} · 第{idx}页", cleaned))
                    acc.text_parsed_pages += 1
                    if acc.content_category == "UNKNOWN":
                        acc.content_category = "MEDICAL_RECORD"
                else:
                    candidates.append(
                        _VisionCandidate(
                            file_name=file_input.file_name,
                            file_path=safe_path,
                            page_no=idx,
                            is_pdf=True,
                            zero_based_pdf_index=idx - 1,
                            fallback_text=redact_medical_pii(self._normalize_multiline(raw_text)),
                        )
                    )
        except Exception:
            acc.warnings.append(f"PDF《{file_input.file_name}》格式损坏或无法读取，请检查原件")

    async def _process_vision_candidates(
        self,
        *,
        candidates: list[_VisionCandidate],
        max_vlm_pages: int,
        request: DocumentParseRequest,
        acc: _ParseAccumulator,
    ) -> None:
        """
        对图像与扫描 PDF 候选页执行预处理、页数预算控制及多模态视觉抽取

        @param candidates 候选页面列表
        @param max_vlm_pages 单次最大视觉解析页数
        @param request 原始文档解析请求
        @param acc 解析状态聚合器
        @author xiaoqi
        @date 2026-12-15
        """
        if not candidates:
            return

        if not self._vlm_client.is_ready:
            acc.degraded = True
            acc.vlm_unready_pages += len(candidates)
            for item in candidates:
                if item.fallback_text:
                    acc.text_sections.append((f"{item.file_name} · 第{item.page_no}页", item.fallback_text))
                    acc.text_parsed_pages += 1
                    acc.vlm_unready_pages = max(0, acc.vlm_unready_pages - 1)
            if acc.vlm_unready_pages > 0:
                acc.warnings.append(
                    "当前未启用多模态视觉模型（VLM_PROVIDER=mock），仅保留附件元信息，未解析图像内化验数值，请结合原件或启用视觉模型后重新解析"
                )
            return

        context_parts = [p for p in [request.title, request.doc_type_label] if p and p.strip()]
        context_hint = " / ".join(context_parts)

        # 对超过上限的候选页明确记录覆盖率缺口并回退保留底层文本（如有）
        allowed_candidates = candidates[:max_vlm_pages]
        skipped_candidates = candidates[max_vlm_pages:]
        if skipped_candidates:
            acc.vlm_skipped_limit_pages += len(skipped_candidates)
            for skipped in skipped_candidates:
                if skipped.fallback_text:
                    acc.text_sections.append(
                        (f"{skipped.file_name} · 第{skipped.page_no}页(文本摘录)", skipped.fallback_text)
                    )
            acc.warnings.append(
                f"视觉页数超出单次上限（已限制最多 {max_vlm_pages} 页），剩余 {len(skipped_candidates)} 页未做图像精读"
            )

        # 按 PDF 文件路径缓存已打开的 pypdfium2 文档，避免重复打开同一多页 PDF
        opened_pdfs: dict[Path, pdfium.PdfDocument] = {}
        try:
            for candidate in allowed_candidates:
                try:
                    if candidate.is_pdf:
                        pdf_doc = opened_pdfs.get(candidate.file_path)
                        if pdf_doc is None:
                            pdf_doc = await asyncio.to_thread(pdfium.PdfDocument, str(candidate.file_path))
                            opened_pdfs[candidate.file_path] = pdf_doc
                        jpeg_bytes = await asyncio.to_thread(
                            render_pdf_page_to_jpeg,
                            pdf_doc,
                            candidate.zero_based_pdf_index,
                        )
                    else:
                        raw_bytes = await asyncio.to_thread(candidate.file_path.read_bytes)
                        jpeg_bytes = await asyncio.to_thread(preprocess_image_bytes_to_jpeg, raw_bytes)
                except Exception as exc:
                    acc.warnings.append(
                        f"附件《{candidate.file_name}》第 {candidate.page_no} 页图像预处理失败：{exc}"
                    )
                    if candidate.fallback_text:
                        acc.text_sections.append(
                            (f"{candidate.file_name} · 第{candidate.page_no}页", candidate.fallback_text)
                        )
                        acc.text_parsed_pages += 1
                    continue

                try:
                    vlm_data = await self._vlm_client.extract_from_image(
                        jpeg_bytes,
                        page_no=candidate.page_no,
                        context_hint=context_hint,
                    )
                    acc.used_vlm = True
                    acc.vlm_parsed_pages += 1
                except Exception as exc:
                    acc.degraded = True
                    acc.warnings.append(
                        f"附件《{candidate.file_name}》第 {candidate.page_no} 页视觉识别暂时失败：{exc}"
                    )
                    if candidate.fallback_text:
                        acc.text_sections.append(
                            (f"{candidate.file_name} · 第{candidate.page_no}页", candidate.fallback_text)
                        )
                        acc.text_parsed_pages += 1
                    continue

                if self._merge_vlm_page_result(candidate, vlm_data, acc):
                    # 触发原始影像安全护栏时立即中断后续视觉页解析
                    return
        finally:
            for pdf_doc in opened_pdfs.values():
                try:
                    pdf_doc.close()
                except Exception:
                    pass

    def _merge_vlm_page_result(
        self,
        candidate: _VisionCandidate,
        vlm_data: dict[str, Any],
        acc: _ParseAccumulator,
    ) -> bool:
        """
        合并单页 VLM 提取结果并执行原始影像护栏、非医疗提醒与参考区间交叉校验

        @param candidate 来源页信息
        @param vlm_data VLM 返回的 JSON 字典
        @param acc 解析状态聚合器
        @return 返回 True 表示触发原始影像安全护栏需立即中止流程
        @author xiaoqi
        @date 2026-12-15
        """
        raw_cat = str(vlm_data.get("contentCategory") or "UNKNOWN").strip().upper()
        category: DocumentContentCategory = (
            raw_cat if raw_cat in _VALID_CATEGORIES else "UNKNOWN"  # type: ignore[assignment]
        )
        raw_quality = str(vlm_data.get("qualityLevel") or "UNKNOWN").strip().upper()
        quality: DocumentQualityLevel = (
            raw_quality if raw_quality in _VALID_QUALITIES else "UNKNOWN"  # type: ignore[assignment]
        )
        if _QUALITY_SEVERITY.get(quality, 0) >= _QUALITY_SEVERITY.get(acc.quality_level, 0):
            acc.quality_level = quality

        # 1、原始医学影像安全护栏拦截
        if category == "RAW_MEDICAL_IMAGE":
            acc.content_category = "RAW_MEDICAL_IMAGE"
            acc.guardrail_blocked = True
            acc.guardrail_reason = RAW_IMAGE_GUARDRAIL_REASON
            acc.lab_items.clear()
            acc.summaries.clear()
            acc.text_sections.clear()
            return True

        # 2、非医疗文档提示
        if category == "NON_MEDICAL":
            acc.warnings.append(
                f"附件《{candidate.file_name}》第 {candidate.page_no} 页疑似非医疗资料，请核对是否误传无关图片"
            )
            if acc.content_category == "UNKNOWN":
                acc.content_category = "NON_MEDICAL"
            return False

        if acc.content_category in {"UNKNOWN", "NON_MEDICAL"} or category == "LAB_REPORT":
            acc.content_category = category

        # 3、合并日期、摘要与质量警告
        extracted_date = str(vlm_data.get("examDate") or "").strip()
        if extracted_date and re.match(r"^\d{4}-\d{2}-\d{2}$", extracted_date):
            acc.exam_date = extracted_date

        if quality in {"BLURRY", "PARTIAL_OCCLUDED", "HANDWRITTEN"}:
            acc.warnings.append(
                f"第 {candidate.page_no} 页存在{_QUALITY_LABELS.get(quality, '清晰度问题')}，标有 {UNCERTAIN_PLACEHOLDER} 的内容请对照原件确认"
            )

        for w in vlm_data.get("warnings") or []:
            text = str(w or "").strip()
            if text:
                acc.warnings.append(text)

        summary = str(vlm_data.get("summaryText") or "").strip()
        if summary:
            acc.summaries.append(summary)

        extracted_text = str(vlm_data.get("extractedText") or "").strip()
        if extracted_text:
            acc.text_sections.append(
                (f"{candidate.file_name} · 第{candidate.page_no}页", redact_medical_pii(extracted_text))
            )

        # 4、提取并逐条用代码复核参考区间
        for raw_item in vlm_data.get("labItems") or []:
            if not isinstance(raw_item, dict):
                continue
            name = str(raw_item.get("name") or "").strip()
            value = str(raw_item.get("value") or "").strip()
            if not name or not value:
                continue
            raw_flag = str(raw_item.get("flag") or "UNKNOWN").strip().upper()
            flag: LabItemFlag = raw_flag if raw_flag in _VALID_FLAGS else "UNKNOWN"  # type: ignore[assignment]
            uncertain = bool(raw_item.get("uncertain")) or (
                UNCERTAIN_PLACEHOLDER in name or UNCERTAIN_PLACEHOLDER in value
            )
            item = LabItem(
                name=redact_medical_pii(name),
                value=redact_medical_pii(value),
                unit=str(raw_item.get("unit") or "").strip(),
                ref_range=str(raw_item.get("refRange") or raw_item.get("ref_range") or "").strip(),
                flag=flag,
                page=candidate.page_no,
                uncertain=uncertain,
            )
            verified_item = verify_lab_item_against_ref_range(item)
            acc.lab_items.append(verified_item)

        return False

    @staticmethod
    def _is_pdf_file(file_input: DocumentFileInput, safe_path: Path) -> bool:
        """
        判断文件是否为 PDF 文档（结合扩展名、MIME 与文件头魔数）

        @param file_input 请求传入的附件元信息
        @param safe_path 磁盘文件绝对路径
        @return 是 PDF 返回 True
        @author xiaoqi
        @date 2026-12-15
        """
        ext = (file_input.file_ext or safe_path.suffix.lstrip(".")).strip().lower()
        mime = (file_input.mime_type or "").strip().lower()
        if ext == "pdf" or mime == "application/pdf":
            return True
        try:
            with safe_path.open("rb") as f:
                return f.read(5) == b"%PDF-"
        except Exception:
            return False

    @staticmethod
    def _build_page_coverage(acc: _ParseAccumulator) -> str:
        """
        生成向用户与下游模型披露的页码解析覆盖率说明

        @param acc 解析状态聚合器
        @return 页码覆盖率文本说明
        @author xiaoqi
        @date 2026-12-15
        """
        if acc.total_pages <= 0:
            return "未检测到可解析页面"
        parsed = acc.text_parsed_pages + acc.vlm_parsed_pages
        if parsed == acc.total_pages:
            return (
                f"共 {acc.total_pages} 页，已全部解析"
                f"（文本直抽 {acc.text_parsed_pages} 页，视觉解析 {acc.vlm_parsed_pages} 页）"
            )
        if acc.vlm_unready_pages > 0:
            return (
                f"共 {acc.total_pages} 页，已文本直抽 {acc.text_parsed_pages} 页，"
                f"另有 {acc.vlm_unready_pages} 页图像或扫描页待启用多模态视觉模型后解析"
            )
        remaining = max(0, acc.total_pages - parsed)
        return (
            f"共 {acc.total_pages} 页，已解析 {parsed} 页"
            f"（文本 {acc.text_parsed_pages} 页 + 视觉 {acc.vlm_parsed_pages} 页），"
            f"其余 {remaining} 页超出单次上限待二期长文档路由覆盖"
        )

    @staticmethod
    def _resolve_provider_tag(acc: _ParseAccumulator) -> str:
        """
        根据实际执行路径计算响应 provider 标识

        @param acc 解析状态聚合器
        @return 提供方标记（mock / openai / hybrid）
        @author xiaoqi
        @date 2026-12-15
        """
        if acc.used_vlm and acc.text_parsed_pages > 0:
            return "hybrid"
        if acc.used_vlm:
            return "openai"
        return "mock"

    @staticmethod
    def _normalize_multiline(text: str) -> str:
        """
        规范化换行并压缩连续空行

        @param text 原始提取文本
        @return 清洗后的文本
        @author xiaoqi
        @date 2026-12-15
        """
        unified = text.replace("\r\n", "\n").replace("\r", "\n")
        return re.sub(r"\n{3,}", "\n\n", unified).strip()

    @staticmethod
    def _dedup_list(items: list[str]) -> list[str]:
        """
        按出现顺序对字符串列表去重并过滤空值

        @param items 原始字符串列表
        @return 去重后的字符串列表
        @author xiaoqi
        @date 2026-12-15
        """
        seen: set[str] = set()
        result: list[str] = []
        for item in items:
            cleaned = item.strip()
            if cleaned and cleaned not in seen:
                seen.add(cleaned)
                result.append(cleaned)
        return result
