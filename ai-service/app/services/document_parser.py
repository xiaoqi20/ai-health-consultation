"""
医学文档解析与中文标点语义切片服务

@author xiaoqi
@date 2026-12-04
"""

from dataclasses import dataclass
from datetime import datetime
from pathlib import Path
import re
from typing import TYPE_CHECKING

from langchain_text_splitters import RecursiveCharacterTextSplitter
import pypdfium2 as pdfium
from pypdf import PdfReader

from app.schemas.rag import RagDocIndexRequest

if TYPE_CHECKING:
    from app.services.vlm_client import VlmClientService

# Markdown 标题行匹配正则（支持 1~4 级标题）
_MD_HEADING_RE = re.compile(r"^\s{0,3}(#{1,4})\s+(.+?)\s*$")

# 中文医学文档常见小节标记匹配正则（如【适应症】【禁忌】【注意事项】）
_MEDICAL_TAG_RE = re.compile(r"^\s*(【[^】]{1,24}】)\s*(.*)$")


@dataclass(slots=True)
class ParsedChunk:
    """
    医学文档切片及元数据载体

    @param chunk_id 切片全局唯一主键
    @param doc_id 所属知识库文档标识
    @param title 文档标题
    @param category 医学分类标签
    @param section 所属章节或页码标识
    @param updated_at 最新更新时间字符串
    @param content 切片正文文本
    @author xiaoqi
    @date 2026-12-04
    """

    chunk_id: str
    doc_id: int
    title: str
    category: str
    section: str
    updated_at: str
    content: str


class DocumentParser:
    """
    医学文档解析与中文标点语义切分器，兼顾小节完整性与切片粒度

    @author xiaoqi
    @date 2026-12-04
    """

    def __init__(
        self,
        chunk_size: int = 420,
        chunk_overlap: int = 50,
        allowed_root: Path | None = None,
    ) -> None:
        """
        初始化医学文档切分器并配置中文标点优先分隔符

        @param chunk_size 目标切片字符上限
        @param chunk_overlap 相邻切片重叠字符数
        @param allowed_root 允许读取本地文件的安全根目录白名单（为空时不限制）
        @author xiaoqi
        @date 2026-12-04
        """
        self._chunk_size = max(150, chunk_size)
        self._chunk_overlap = min(max(0, chunk_overlap), self._chunk_size // 2)
        self._allowed_root = allowed_root.expanduser().resolve() if allowed_root is not None else None
        self._splitter = RecursiveCharacterTextSplitter(
            chunk_size=self._chunk_size,
            chunk_overlap=self._chunk_overlap,
            separators=["\n\n", "\n", "。", "；", "！", "？", "，", " ", ""],
            length_function=len,
            is_separator_regex=False,
        )

    def parse_and_split(self, request: RagDocIndexRequest) -> list[ParsedChunk]:
        """
        解析 PDF/TXT/MD 文档并切分为带医学元数据的文本片段

        @param request 知识库文档解析入参
        @return 带完整医学元数据的切片列表
        @author xiaoqi
        @date 2026-12-04
        """
        # 1、提取带章节标题的正文段落集合
        sections = self._extract_sections(request)
        return self._build_chunks_from_sections(request, sections)

    async def parse_and_split_async(
        self,
        request: RagDocIndexRequest,
        vlm_client: "VlmClientService | None" = None,
        max_vlm_pages: int = 15,
    ) -> list[ParsedChunk]:
        """
        异步解析知识库文档并在遇到纯扫描 PDF 页面时按上限调用 VLM 视觉模型兜底抽取正文

        @param request 知识库文档解析入参
        @param vlm_client 可选的多模态视觉客户端实例
        @param max_vlm_pages 单份知识库文档允许视觉识别的最大扫描页数
        @return 带完整医学元数据的切片列表
        @author xiaoqi
        @date 2026-12-15
        """
        sections = await self._extract_sections_async(
            request=request,
            vlm_client=vlm_client,
            max_vlm_pages=max_vlm_pages,
        )
        return self._build_chunks_from_sections(request, sections)

    def _build_chunks_from_sections(
        self,
        request: RagDocIndexRequest,
        sections: list[tuple[str, str]],
    ) -> list[ParsedChunk]:
        """
        将提取后的章节正文规范化并切分为带医学元数据的切片列表

        @param request 知识库文档解析入参
        @param sections (章节名称, 章节正文) 二元组列表
        @return 带完整医学元数据的切片列表
        @author xiaoqi
        @date 2026-12-15
        """
        title = request.title.strip()
        category = request.category.strip()
        updated_at = (
            request.updated_at.strip()
            if request.updated_at and request.updated_at.strip()
            else datetime.now().strftime("%Y-%m-%d %H:%M:%S")
        )[:64]

        # 2、逐章节规范化正文并按中文标点语义切分，封装切片元数据
        chunks: list[ParsedChunk] = []
        seq = 1
        for section_name, section_body in sections:
            cleaned_body = self._normalize_text(section_body)
            if not cleaned_body:
                continue

            pieces = self._splitter.split_text(cleaned_body)
            for piece in pieces:
                text = piece.strip()
                if not text:
                    continue
                chunks.append(
                    ParsedChunk(
                        chunk_id=f"{request.doc_id}_{seq}",
                        doc_id=request.doc_id,
                        title=title[:200],
                        category=category[:64],
                        section=section_name[:120] or "正文",
                        updated_at=updated_at,
                        content=text[:3800],
                    )
                )
                seq += 1

        # 3、无有效非空切片时拒绝入库，防止空索引污染
        if not chunks:
            raise ValueError("文档正文为空，无法生成知识切片")
        return chunks

    def _resolve_safe_file_path(self, raw_path: str) -> Path:
        """
        校验并解析本地知识库文档文件路径，防止目录穿越读取越界系统文件

        @param raw_path 待校验的本地文件路径字符串
        @return 规范化后的安全文件绝对路径
        @author xiaoqi
        @date 2026-12-17
        """
        candidate = Path(raw_path.strip()).expanduser().resolve()
        if self._allowed_root is not None and not candidate.is_relative_to(self._allowed_root):
            raise ValueError("知识库文档文件路径超出允许读取的安全根目录范围")
        if not candidate.exists() or not candidate.is_file():
            raise FileNotFoundError(f"知识库文档文件不存在: {candidate.name}")
        return candidate

    def _extract_sections(self, request: RagDocIndexRequest) -> list[tuple[str, str]]:
        """
        按文档来源与格式提取带章节名称的正文段落列表

        @param request 知识库文档解析入参
        @return (章节名称, 章节正文) 二元组列表
        @author xiaoqi
        @date 2026-12-04
        """
        if request.raw_text and request.raw_text.strip():
            return self._split_markdown_or_text_sections(request.raw_text)

        if not request.file_path or not request.file_path.strip():
            raise ValueError("必须提供待解析的文件路径或纯文本内容")

        file_path = self._resolve_safe_file_path(request.file_path)

        if request.file_ext == "pdf":
            return self._read_pdf_sections(file_path)

        raw_content = self._read_text_file(file_path)
        return self._split_markdown_or_text_sections(raw_content)

    async def _extract_sections_async(
        self,
        *,
        request: RagDocIndexRequest,
        vlm_client: "VlmClientService | None",
        max_vlm_pages: int,
    ) -> list[tuple[str, str]]:
        """
        异步提取知识库文档正文，遇到扫描型 PDF 页且视觉模型可用时执行视觉转录补全

        @param request 知识库文档解析入参
        @param vlm_client 可选多模态视觉客户端
        @param max_vlm_pages 扫描页视觉识别上限
        @return (章节名称, 章节正文) 二元组列表
        @author xiaoqi
        @date 2026-12-15
        """
        import asyncio

        if request.raw_text and request.raw_text.strip():
            return await asyncio.to_thread(self._split_markdown_or_text_sections, request.raw_text)

        if not request.file_path or not request.file_path.strip():
            raise ValueError("必须提供待解析的文件路径或纯文本内容")

        file_path = self._resolve_safe_file_path(request.file_path)

        if request.file_ext == "pdf":
            return await self._read_pdf_sections_async(
                file_path=file_path,
                vlm_client=vlm_client,
                max_vlm_pages=max_vlm_pages,
            )

        raw_content = await asyncio.to_thread(self._read_text_file, file_path)
        return await asyncio.to_thread(self._split_markdown_or_text_sections, raw_content)

    async def _read_pdf_sections_async(
        self,
        *,
        file_path: Path,
        vlm_client: "VlmClientService | None",
        max_vlm_pages: int,
    ) -> list[tuple[str, str]]:
        """
        逐页提取 PDF 文本，对文本稀疏的扫描页在允许范围内调用 VLM 视觉模型识别

        @param file_path 本地 PDF 文件路径
        @param vlm_client 可选多模态视觉客户端
        @param max_vlm_pages 单文档视觉识别页数上限
        @return (页码标题, 页面正文) 二元组列表
        @author xiaoqi
        @date 2026-12-15
        """
        import asyncio
        from app.services.medical_doc_parser import render_pdf_page_to_jpeg

        def _scan_text_pages() -> list[tuple[int, str]]:
            reader = PdfReader(str(file_path))
            return [
                (idx, self._normalize_text(page.extract_text() or ""))
                for idx, page in enumerate(reader.pages, start=1)
            ]

        page_texts = await asyncio.to_thread(_scan_text_pages)
        sections: list[tuple[str, str]] = []
        scan_candidates: list[int] = []

        for idx, page_text in page_texts:
            non_ws_len = len(re.sub(r"\s+", "", page_text))
            if non_ws_len >= 30:
                sections.append((f"第 {idx} 页", page_text))
            else:
                scan_candidates.append(idx)

        if scan_candidates and vlm_client is not None and vlm_client.is_ready:
            limited_pages = scan_candidates[: max(1, max_vlm_pages)]
            pdf_doc = await asyncio.to_thread(pdfium.PdfDocument, str(file_path))
            try:
                for page_no in limited_pages:
                    jpeg_bytes = await asyncio.to_thread(
                        render_pdf_page_to_jpeg,
                        pdf_doc,
                        page_no - 1,
                    )
                    ocr_text = self._normalize_text(
                        await vlm_client.extract_plain_text_from_image(jpeg_bytes, page_no=page_no)
                    )
                    if ocr_text:
                        sections.append((f"第 {page_no} 页（视觉提取）", ocr_text))
            finally:
                try:
                    pdf_doc.close()
                except Exception:
                    pass

        if not sections:
            raise ValueError("PDF 文件未能提取到有效文字内容（可能是纯扫描图片，请启用 VLM 视觉解析后重试）")

        # 保持页码自然顺序
        def _page_sort_key(item: tuple[str, str]) -> int:
            m = re.search(r"第\s*(\d+)\s*页", item[0])
            return int(m.group(1)) if m else 0

        sections.sort(key=_page_sort_key)
        return sections

    def _read_text_file(self, file_path: Path) -> str:
        """
        读取纯文本或 Markdown 文件，优先 UTF-8 并在需要时回退 GB18030

        @param file_path 本地文件路径
        @return 解码后的文本内容
        @author xiaoqi
        @date 2026-12-04
        """
        data = file_path.read_bytes()
        for encoding in ("utf-8-sig", "utf-8", "gb18030"):
            try:
                return data.decode(encoding)
            except UnicodeDecodeError:
                continue
        raise ValueError(f"无法识别文本文件编码: {file_path.name}")

    def _read_pdf_sections(self, file_path: Path) -> list[tuple[str, str]]:
        """
        逐页提取 PDF 正文，以页码作为章节标识以保留出处定位

        @param file_path 本地 PDF 文件路径
        @return (页码标题, 页面正文) 二元组列表
        @author xiaoqi
        @date 2026-12-04
        """
        reader = PdfReader(str(file_path))
        sections: list[tuple[str, str]] = []
        for idx, page in enumerate(reader.pages, start=1):
            page_text = self._normalize_text(page.extract_text() or "")
            if page_text:
                sections.append((f"第 {idx} 页", page_text))
        if not sections:
            raise ValueError("PDF 文件未能提取到有效文字内容（可能是纯扫描图片）")
        return sections

    def _split_markdown_or_text_sections(self, text: str) -> list[tuple[str, str]]:
        """
        识别 Markdown 标题及常见医学小节标签，保持局部语义内聚

        @param text 原始文档正文文本
        @return (小节名称, 小节正文) 二元组列表
        @author xiaoqi
        @date 2026-12-04
        """
        normalized = self._normalize_text(text)
        if not normalized:
            return []

        sections: list[tuple[str, str]] = []
        current_section = "正文"
        buffer: list[str] = []

        for line in normalized.splitlines():
            md_match = _MD_HEADING_RE.match(line)
            if md_match:
                if buffer:
                    sections.append((current_section, "\n".join(buffer)))
                    buffer.clear()
                current_section = md_match.group(2).strip("# ").strip() or "正文"
                continue

            tag_match = _MEDICAL_TAG_RE.match(line)
            if tag_match:
                if buffer:
                    sections.append((current_section, "\n".join(buffer)))
                    buffer.clear()
                current_section = tag_match.group(1).strip("【】").strip() or "正文"
                trailing = tag_match.group(2).strip()
                if trailing:
                    buffer.append(trailing)
                continue

            buffer.append(line)

        if buffer:
            sections.append((current_section, "\n".join(buffer)))
        return sections

    @staticmethod
    def _normalize_text(text: str) -> str:
        """
        统一换行符并压缩多余空行，减少无意义空白干扰切片

        @param text 待清洗的原始字符串
        @return 规范化后的文本
        @author xiaoqi
        @date 2026-12-04
        """
        unified = text.replace("\r\n", "\n").replace("\r", "\n")
        unified = re.sub(r"\n{3,}", "\n\n", unified)
        return unified.strip()
