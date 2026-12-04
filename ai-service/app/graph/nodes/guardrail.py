"""急危重症关键词与高风险意图拦截节点骨架（Phase 4.3 实现）。"""

from typing import Any

from app.graph.state import ConsultGraphState


async def guardrail_node(state: ConsultGraphState) -> dict[str, Any]:
    """检测高危症状或高风险意图，命中时截断常规流程并直接引导线下急诊就医。"""
    raise NotImplementedError("TODO(Phase 4.3): 待实现急危重症安全护栏拦截逻辑")
