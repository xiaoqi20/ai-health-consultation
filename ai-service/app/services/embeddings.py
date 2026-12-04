"""向量化 Embedding 客户端服务骨架（Phase 4.2 实现）。"""

from app.core.config import Settings


class EmbeddingService:
    """文本向量编码服务骨架，预留 OpenAI 兼容模型与 mock 离线分支。"""

    def __init__(self, settings: Settings) -> None:
        self._settings = settings

    async def initialize(self) -> None:
        """应用启动生命周期预留的客户端初始化钩子。"""
        return None

    async def embed_documents(self, texts: list[str]) -> list[list[float]]:
        """批量将知识库切片文本编码为稠密向量。"""
        raise NotImplementedError("TODO(Phase 4.2): 待实现知识库文档批量向量化")

    async def embed_query(self, text: str) -> list[float]:
        """将检索查询文本编码为稠密向量。"""
        raise NotImplementedError("TODO(Phase 4.2): 待实现查询向量化与 mock 分支")

    async def close(self) -> None:
        """应用关闭生命周期预留的客户端资源释放钩子。"""
        return None
