"""结构化健康参考生成与免责声明封装节点骨架（Phase 4.3 实现）。"""

from typing import Any

from app.graph.state import ConsultGraphState


async def generator_node(state: ConsultGraphState) -> dict[str, Any]:
    """基于检索参考资料与系统 Prompt 生成结构化健康参考卡片与免责声明。"""
    raise NotImplementedError("TODO(Phase 4.3): 待实现健康参考回答与引用溯源生成")
