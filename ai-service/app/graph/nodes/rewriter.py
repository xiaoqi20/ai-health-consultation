"""结合上下文与已授权信息改写检索词节点骨架（Phase 4.3 实现）。"""

from typing import Any

from app.graph.state import ConsultGraphState


async def rewriter_node(state: ConsultGraphState) -> dict[str, Any]:
    """根据当前问题、多轮历史、脱敏档案及关联资料元信息生成规范医学检索 Query。"""
    raise NotImplementedError("TODO(Phase 4.3): 待实现医疗检索 Query 改写逻辑")
