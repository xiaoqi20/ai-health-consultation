"""医学知识库混合检索节点骨架（Phase 4.3 实现）。"""

from typing import Any

from app.graph.state import ConsultGraphState


async def retriever_node(state: ConsultGraphState) -> dict[str, Any]:
    """调用 Milvus 存储服务执行 Dense + BM25 RRF 混合检索并召回 Top 片段。"""
    raise NotImplementedError("TODO(Phase 4.3): 待实现 Milvus 混合检索节点逻辑")
