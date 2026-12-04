"""Milvus Standalone 向量库存储与混合检索封装骨架（Phase 4.2 实现）。"""

from dataclasses import dataclass

from app.core.config import Settings
from app.services.document_parser import ParsedChunk


@dataclass(slots=True)
class RetrievedChunk:
    """检索召回的医学知识片段及融合得分。"""

    chunk_id: str
    doc_id: int
    title: str
    category: str
    section: str
    content: str
    score: float = 0.0


class MilvusStore:
    """基于现代 MilvusClient / langchain-milvus 的知识库混合检索封装骨架。"""

    def __init__(self, settings: Settings) -> None:
        self._settings = settings

    async def initialize(self) -> None:
        """初始化异步 Milvus 客户端并确保知识库集合可用。"""
        return None

    async def ensure_collection(self) -> None:
        """按规范 Schema 创建或加载知识库向量集合。"""
        raise NotImplementedError("TODO(Phase 4.2): 待实现 Milvus Collection Schema 初始化")

    async def upsert_chunks(self, chunks: list[ParsedChunk], vectors: list[list[float]]) -> int:
        """将切片文本及向量写入 Milvus 集合。"""
        raise NotImplementedError("TODO(Phase 4.2): 待实现切片入库写入逻辑")

    async def delete_by_doc_id(self, doc_id: int) -> int:
        """按知识文档主键精准删除已有向量切片以支持重建索引。"""
        raise NotImplementedError("TODO(Phase 4.2): 待实现按文档标识删除向量切片")

    async def hybrid_search(
        self,
        query_text: str,
        query_vector: list[float],
        top_k: int = 5,
    ) -> list[RetrievedChunk]:
        """执行稠密向量 + 稀疏关键词 RRF 混合检索并返回高相关片段。"""
        raise NotImplementedError("TODO(Phase 4.2): 待实现混合检索与召回压缩")

    async def close(self) -> None:
        """释放 Milvus 客户端连接。"""
        return None
