"""医学文档解析与语义切片服务骨架（Phase 4.2 实现）。"""

from dataclasses import dataclass

from app.schemas.rag import RagDocIndexRequest


@dataclass(slots=True)
class ParsedChunk:
    """医学文档切片及元数据载体。"""

    chunk_id: str
    doc_id: int
    title: str
    category: str
    section: str
    updated_at: str
    content: str


class DocumentParser:
    """医学文档解析与中文标点语义切分器骨架。"""

    def parse_and_split(self, request: RagDocIndexRequest) -> list[ParsedChunk]:
        """解析 PDF/TXT/MD 文档并切分为带医学元数据的文本片段。"""
        raise NotImplementedError("TODO(Phase 4.2): 待实现医学文档解析与语义切片逻辑")
