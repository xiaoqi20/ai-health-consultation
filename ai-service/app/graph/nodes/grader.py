"""检索片段相关性与证据充分性评估节点骨架（Phase 4.3 实现）。"""

from typing import Any

from app.graph.state import ConsultGraphState


async def grader_node(state: ConsultGraphState) -> dict[str, Any]:
    """评估召回的医学切片与用户咨询相关性，证据不足时触发保守安全降级标记。"""
    raise NotImplementedError("TODO(Phase 4.3): 待实现检索相关性评估与保守兜底分流")
