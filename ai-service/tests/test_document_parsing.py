"""
病历/化验单多模态解析、复杂医疗数据护栏、问诊附件实时提取与扫描件知识库测试

@author xiaoqi
@date 2026-12-15
"""

import io
from pathlib import Path

from httpx import ASGITransport, AsyncClient
from PIL import Image
from pypdf import PdfWriter
import pytest

from app.api.deps import get_container
from app.core.config import Settings, get_settings
from app.core.security import INTERNAL_TOKEN_HEADER
from app.main import create_app
from app.schemas.document import DocumentFileInput, DocumentParseRequest, LabItem
from app.schemas.rag import RagDocIndexRequest
from app.services.document_parser import DocumentParser
from app.services.medical_doc_parser import (
    MedicalDocumentParser,
    preprocess_image_bytes_to_jpeg,
    redact_medical_pii,
    verify_lab_item_against_ref_range,
)
from app.services.vlm_client import VlmClientService
from tests.conftest import TEST_INTERNAL_TOKEN


def _build_text_pdf_bytes(text: str) -> bytes:
    """
    构造包含单页可提取英文字符流的标准 PDF 字节

    @param text 写入 PDF 正文流的可打印文本
    @return PDF 二进制字节
    @author xiaoqi
    @date 2026-12-15
    """
    safe_text = text.replace("(", "[").replace(")", "]")
    stream = f"BT\n/F1 12 Tf\n72 720 Td\n({safe_text}) Tj\nET\n".encode("latin1")
    objects = [
        b"1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n",
        b"2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n",
        (
            b"3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] "
            b"/Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>\nendobj\n"
        ),
        b"4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n",
        f"5 0 obj\n<< /Length {len(stream)} >>\nstream\n".encode("latin1")
        + stream
        + b"endstream\nendobj\n",
    ]
    parts = [b"%PDF-1.4\n"]
    offsets = [0]
    for obj in objects:
        offsets.append(sum(len(p) for p in parts))
        parts.append(obj)
    xref_pos = sum(len(p) for p in parts)
    xref_lines = [f"xref\n0 {len(objects) + 1}\n0000000000 65535 f \n".encode("latin1")]
    for off in offsets[1:]:
        xref_lines.append(f"{off:010d} 00000 n \n".encode("latin1"))
    trailer = (
        f"trailer\n<< /Size {len(objects) + 1} /Root 1 0 R >>\n"
        f"startxref\n{xref_pos}\n%%EOF\n"
    ).encode("latin1")
    return b"".join(parts + xref_lines + [trailer])


def _build_image_pdf_bytes(width: int = 320, height: int = 240) -> bytes:
    """
    构造无任何文字层的纯图像扫描件 PDF 字节

    @param width 页面图像宽度
    @param height 页面图像高度
    @return 纯扫描页 PDF 二进制字节
    @author xiaoqi
    @date 2026-12-15
    """
    img = Image.new("RGB", (width, height), color=(248, 249, 250))
    buf = io.BytesIO()
    img.save(buf, format="PDF")
    return buf.getvalue()


def _build_hybrid_pdf(target_path: Path) -> None:
    """
    构造第 1 页含文本层、第 2 页纯图像扫描层的混合型 PDF 文件

    @param target_path 输出混合 PDF 路径
    @return None
    @author xiaoqi
    @date 2026-12-15
    """
    from pypdf import PdfReader

    text_reader = PdfReader(
        io.BytesIO(
            _build_text_pdf_bytes(
                "Outpatient Clinic Visit Record Glucose 6.9 mmol/L Hypertension Follow-up"
            )
        )
    )
    scan_reader = PdfReader(io.BytesIO(_build_image_pdf_bytes()))
    writer = PdfWriter()
    writer.add_page(text_reader.pages[0])
    writer.add_page(scan_reader.pages[0])
    with target_path.open("wb") as f:
        writer.write(f)


class _StubVlmClient(VlmClientService):
    """测试专用可编程多模态视觉模型桩，不发起任何外部网络请求"""

    def __init__(self, settings: Settings, page_responses: dict[int, dict] | None = None) -> None:
        super().__init__(settings)
        self._page_responses = page_responses or {}
        self.called_pages: list[int] = []

    @property
    def is_ready(self) -> bool:
        return True

    async def extract_from_image(
        self,
        image_jpeg_bytes: bytes,
        page_no: int,
        context_hint: str = "",
    ) -> dict:
        _ = (image_jpeg_bytes, context_hint)
        self.called_pages.append(page_no)
        return self._page_responses.get(
            page_no,
            {
                "contentCategory": "LAB_REPORT",
                "qualityLevel": "GOOD",
                "examDate": "2026-12-10",
                "summaryText": "空腹血糖轻度升高，余常规项大致正常。",
                "extractedText": "空腹血糖 7.2 mmol/L，参考区间 3.9-6.1。",
                "labItems": [
                    {
                        "name": "空腹血糖",
                        "value": "7.2",
                        "unit": "mmol/L",
                        "refRange": "3.9-6.1",
                        "flag": "HIGH",
                        "uncertain": False,
                    }
                ],
                "warnings": [],
            },
        )

    async def extract_plain_text_from_image(self, image_jpeg_bytes: bytes, page_no: int) -> str:
        _ = image_jpeg_bytes
        self.called_pages.append(page_no)
        return f"第{page_no}页扫描指南：高血压患者居家自测血压建议安静休息5分钟后再测量。"


def test_preprocess_image_exif_rotate_resize_and_pixel_limit() -> None:
    """
    校验图像预处理能够自动校正 EXIF 90 度旋转、缩放超大尺寸并拦截超像素大图

    @return None
    @author xiaoqi
    @date 2026-12-15
    """
    # 1、构造宽高 2400x1200 并带 EXIF Orientation=6（顺时针旋转90度）的图像，校正后应变成竖向且长边<=1536
    img = Image.new("RGBA", (2400, 1200), color=(255, 255, 255, 255))
    exif = Image.Exif()
    exif[274] = 6  # Orientation=6 -> rotate 270 deg CCW
    raw_buf = io.BytesIO()
    img.convert("RGB").save(raw_buf, format="JPEG", exif=exif.tobytes())

    processed_bytes = preprocess_image_bytes_to_jpeg(raw_buf.getvalue())
    with Image.open(io.BytesIO(processed_bytes)) as result_img:
        w, h = result_img.size
        assert h > w
        assert max(w, h) == 1536

    # 2、构造超过 25MP 的畸形图像应被像素上限防爆拦截
    huge = Image.new("RGB", (5100, 5100), color=(255, 255, 255))
    huge_buf = io.BytesIO()
    huge.save(huge_buf, format="PNG")
    with pytest.raises(ValueError, match="超过安全"):
        preprocess_image_bytes_to_jpeg(huge_buf.getvalue())


def test_verify_lab_item_ref_range_and_redact_pii() -> None:
    """
    校验参考区间确定性交叉复核与病历 PII 隐私脱敏

    @return None
    @author xiaoqi
    @date 2026-12-15
    """
    # 1、UNKNOWN 自动根据双边/单边参考区间补全判定
    auto_high = verify_lab_item_against_ref_range(
        LabItem(name="空腹血糖", value="7.1 mmol/L", ref_range="3.9-6.1", flag="UNKNOWN")
    )
    assert auto_high.flag == "HIGH"
    assert auto_high.needs_review is False

    auto_upper = verify_lab_item_against_ref_range(
        LabItem(name="低密度脂蛋白", value="4.2", ref_range="<3.4", flag="UNKNOWN")
    )
    assert auto_upper.flag == "HIGH"

    # 2、VLM 标注与数学复核冲突时置 needs_review=True
    conflict = verify_lab_item_against_ref_range(
        LabItem(name="白细胞", value="6.2", ref_range="3.5-9.5", flag="HIGH")
    )
    assert conflict.needs_review is True
    assert "复核不一致" in conflict.review_note

    # 3、模糊占位跳过数字比较并保留标记
    uncertain_item = verify_lab_item_against_ref_range(
        LabItem(name="血红蛋白", value="[模糊待核对]", ref_range="115-150", flag="UNKNOWN", uncertain=True)
    )
    assert uncertain_item.flag == "UNKNOWN"
    assert uncertain_item.needs_review is False

    # 4、PII 隐私字段全部脱敏（同时覆盖带标签字段替换与无标签裸号段掩码）
    raw_labeled = (
        "姓名：张三 身份证号：11010119900307123X 手机号：13812345678 "
        "住院号 202600988 家庭住址：北京市朝阳区建国路88号"
    )
    masked_labeled = redact_medical_pii(raw_labeled)
    assert "张三" not in masked_labeled
    assert "11010119900307123X" not in masked_labeled
    assert "13812345678" not in masked_labeled
    assert "202600988" not in masked_labeled
    assert "建国路88号" not in masked_labeled
    assert "[已脱敏]" in masked_labeled

    raw_unlabeled = "复诊记录号11010119900307123X，备用联系13812345678。"
    masked_unlabeled = redact_medical_pii(raw_unlabeled)
    assert "11010119900307123X" not in masked_unlabeled
    assert "110*************3X" in masked_unlabeled
    assert "13812345678" not in masked_unlabeled
    assert "138****5678" in masked_unlabeled


async def test_path_traversal_blocked_and_hybrid_pdf_split(tmp_path: Path) -> None:
    """
    校验越权路径访问拦截以及混合型 PDF 第1页直抽 + 第2页视觉解析的逐页分流

    @param tmp_path pytest 临时目录夹具
    @return None
    @author xiaoqi
    @date 2026-12-15
    """
    upload_root = tmp_path / "uploads"
    upload_root.mkdir()
    outside_file = tmp_path / "secret.png"
    Image.new("RGB", (60, 60)).save(outside_file, format="PNG")

    settings = Settings(allowed_upload_root=str(upload_root))
    vlm_stub = _StubVlmClient(settings)
    parser = MedicalDocumentParser(settings=settings, vlm_client=vlm_stub)

    # 1、白名单之外路径必须被安全拒绝
    traversal_resp = await parser.parse_documents(
        DocumentParseRequest(
            user_id=101,
            files=[DocumentFileInput(file_name="secret.png", file_path=str(outside_file))],
        )
    )
    assert traversal_resp.status == "FAILED"
    assert "白名单" in traversal_resp.warnings[0]

    # 2、混合 PDF 第1页走 pypdf 零成本直抽，第2页纯图进入 VLM 视觉抽取且不漏页
    hybrid_pdf = upload_root / "hybrid_report.pdf"
    _build_hybrid_pdf(hybrid_pdf)
    resp = await parser.parse_documents(
        DocumentParseRequest(
            user_id=101,
            doc_id=55,
            title="混合病历检验",
            files=[DocumentFileInput(file_id=1, file_name="hybrid_report.pdf", file_path=str(hybrid_pdf))],
        )
    )
    assert resp.status == "SUCCESS"
    assert resp.total_pages == 2
    assert resp.parsed_pages == 2
    assert vlm_stub.called_pages == [2]
    assert "已全部解析" in resp.page_coverage
    assert "空腹血糖" in resp.formatted_text
    assert "Outpatient Clinic Visit Record" in resp.formatted_text


async def test_raw_medical_image_guardrail_and_blurry_placeholder(tmp_path: Path) -> None:
    """
    校验原始医学影像触发安全护栏拦截，以及模糊/手写项保留 [模糊待核对]

    @param tmp_path pytest 临时目录夹具
    @return None
    @author xiaoqi
    @date 2026-12-15
    """
    upload_root = tmp_path / "uploads"
    upload_root.mkdir()
    img_path = upload_root / "scan.png"
    Image.new("RGB", (400, 300), color=(240, 240, 240)).save(img_path, format="PNG")
    settings = Settings(allowed_upload_root=str(upload_root))

    # 1、原始 CT 影像必须阻断抽取，不输出读片结果
    ct_stub = _StubVlmClient(
        settings,
        page_responses={
            1: {
                "contentCategory": "RAW_MEDICAL_IMAGE",
                "qualityLevel": "GOOD",
                "examDate": "",
                "summaryText": "",
                "extractedText": "",
                "labItems": [],
                "warnings": [],
            }
        },
    )
    ct_parser = MedicalDocumentParser(settings=settings, vlm_client=ct_stub)
    blocked_resp = await ct_parser.parse_documents(
        DocumentParseRequest(
            user_id=102,
            files=[DocumentFileInput(file_id=2, file_name="ct_film.png", file_path=str(img_path))],
        )
    )
    assert blocked_resp.status == "BLOCKED"
    assert blocked_resp.guardrail_blocked is True
    assert "文字检查报告单" in blocked_resp.guardrail_reason
    assert blocked_resp.lab_items == []

    # 2、部分模糊/反光项保留 [模糊待核对] 占位与核对提示
    blurry_stub = _StubVlmClient(
        settings,
        page_responses={
            1: {
                "contentCategory": "LAB_REPORT",
                "qualityLevel": "BLURRY",
                "examDate": "2026-12-12",
                "summaryText": "部分数字受反光影响不清。",
                "extractedText": "尿蛋白：[模糊待核对]，身份证号：110101199001011234",
                "labItems": [
                    {
                        "name": "甘油三酯",
                        "value": "[模糊待核对]",
                        "unit": "mmol/L",
                        "refRange": "<1.7",
                        "flag": "UNKNOWN",
                        "uncertain": True,
                    }
                ],
                "warnings": ["右下角有红色印章局部遮挡"],
            }
        },
    )
    blurry_parser = MedicalDocumentParser(settings=settings, vlm_client=blurry_stub)
    blurry_resp = await blurry_parser.parse_documents(
        DocumentParseRequest(
            user_id=102,
            files=[DocumentFileInput(file_id=3, file_name="lab_blurry.png", file_path=str(img_path))],
        )
    )
    assert blurry_resp.status == "SUCCESS"
    assert blurry_resp.quality_level == "BLURRY"
    assert blurry_resp.lab_items[0].uncertain is True
    assert blurry_resp.lab_items[0].value == "[模糊待核对]"
    assert "[模糊待核对]" in blurry_resp.formatted_text
    assert "110101199001011234" not in blurry_resp.formatted_text


async def test_parse_endpoint_and_analyze_record_timeline_with_mock_and_realtime_files(
    tmp_path: Path,
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """
    校验 /internal/ai/documents/parse 路由鉴权降级，以及 /internal/ai/analyze-record 多文档时间轴与附件实时提取

    @param tmp_path pytest 临时目录夹具
    @param monkeypatch pytest 环境变量注入夹具
    @return None
    @author xiaoqi
    @date 2026-12-15
    """
    upload_root = tmp_path / "uploads"
    upload_root.mkdir()
    text_pdf = upload_root / "discharge_summary.pdf"
    text_pdf.write_bytes(_build_text_pdf_bytes("Patient Fasting Blood Glucose 6.8 mmol/L"))
    image_png = upload_root / "photo.png"
    Image.new("RGB", (200, 200), color=(255, 255, 255)).save(image_png, format="PNG")

    monkeypatch.setenv("AI_PROVIDER", "mock")
    monkeypatch.setenv("VLM_PROVIDER", "mock")
    monkeypatch.setenv("AI_INTERNAL_TOKEN", TEST_INTERNAL_TOKEN)
    monkeypatch.setenv("ALLOWED_UPLOAD_ROOT", str(upload_root))
    get_settings.cache_clear()

    app = create_app()
    async with app.router.lifespan_context(app):
        transport = ASGITransport(app=app)
        async with AsyncClient(transport=transport, base_url="http://test") as client:
            # 1、无 token 必须被拒绝
            unauth = await client.post(
                "/internal/ai/documents/parse",
                json={
                    "userId": 1001,
                    "files": [{"fileName": "a.pdf", "filePath": str(text_pdf)}],
                },
            )
            assert unauth.status_code == 401

            # 2、纯文本 PDF 在 VLM=mock 下仍可零成本提取文本
            pdf_resp = await client.post(
                "/internal/ai/documents/parse",
                json={
                    "userId": 1001,
                    "docId": 88,
                    "title": "出院小结",
                    "visitDate": "2026-12-01",
                    "files": [{"fileId": 11, "fileName": "discharge_summary.pdf", "filePath": str(text_pdf)}],
                },
                headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
            )
            assert pdf_resp.status_code == 200
            pdf_body = pdf_resp.json()
            assert pdf_body["status"] == "SUCCESS"
            assert pdf_body["degraded"] is False
            assert "Fasting Blood Glucose 6.8" in pdf_body["formattedText"]

            # 3、纯图片在 VLM=mock 下明确降级提示，不编造数值
            img_resp = await client.post(
                "/internal/ai/documents/parse",
                json={
                    "userId": 1001,
                    "files": [{"fileId": 12, "fileName": "photo.png", "filePath": str(image_png)}],
                },
                headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
            )
            assert img_resp.status_code == 200
            img_body = img_resp.json()
            assert img_body["degraded"] is True
            assert "VLM_PROVIDER=mock" in img_body["warnings"][0]

            # 4、病历分析传入多份跨时期资料与实时 PDF 附件：按最新日期倒序排序并展示提取正文
            analyze_resp = await client.post(
                "/internal/ai/analyze-record",
                json={
                    "userId": 1001,
                    "sessionType": "RECORD_ANALYSIS",
                    "question": "对比我去年和近期的化验变化情况",
                    "libraryDocs": [
                        {
                            "docId": 1,
                            "title": "去年化验单",
                            "docTypeLabel": "检验报告",
                            "visitDate": "2025-05-01",
                            "ocrText": "去年空腹血糖 5.4 mmol/L",
                        },
                        {
                            "docId": 2,
                            "title": "最新体检单",
                            "docTypeLabel": "检验报告",
                            "visitDate": "2026-12-10",
                            "ocrText": "最新空腹血糖 6.9 mmol/L",
                        },
                    ],
                    "uploadedFiles": [
                        {
                            "fileId": 11,
                            "fileName": "discharge_summary.pdf",
                            "fileType": "pdf",
                            "filePath": str(text_pdf),
                            "mimeType": "application/pdf",
                        }
                    ],
                },
                headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
            )
            assert analyze_resp.status_code == 200
            answer_text = analyze_resp.json()["answerText"]
            pos_new = answer_text.find("最新体检单")
            pos_old = answer_text.find("去年化验单")
            assert pos_new != -1 and pos_old != -1 and pos_new < pos_old
            assert "Fasting Blood Glucose 6.8" in answer_text
            assert get_container is not None

    get_settings.cache_clear()


async def test_rag_scanned_pdf_fallback_with_and_without_vlm(tmp_path: Path) -> None:
    """
    校验 RAG 知识库扫描 PDF 在未开启 VLM 时给出清晰错误提示，开启 VLM 时顺利视觉提取并切片入库

    @param tmp_path pytest 临时目录夹具
    @return None
    @author xiaoqi
    @date 2026-12-15
    """
    scanned_pdf = tmp_path / "scanned_guideline.pdf"
    scanned_pdf.write_bytes(_build_image_pdf_bytes())

    parser = DocumentParser(chunk_size=200, chunk_overlap=20)
    rag_req = RagDocIndexRequest(
        doc_id=777,
        title="扫描版高血压指南",
        category="慢病",
        file_ext="pdf",
        file_path=str(scanned_pdf),
    )

    # 1、未开启 VLM 时给出明确错误提示
    with pytest.raises(ValueError, match="启用 VLM 视觉解析"):
        await parser.parse_and_split_async(rag_req, vlm_client=None)

    # 2、开启 VLM 桩后成功视觉识别并切分出带页码来源的切片
    vlm_stub = _StubVlmClient(Settings())
    chunks = await parser.parse_and_split_async(rag_req, vlm_client=vlm_stub, max_vlm_pages=5)
    assert len(chunks) == 1
    assert "视觉提取" in chunks[0].section
    assert "高血压患者居家自测血压" in chunks[0].content
