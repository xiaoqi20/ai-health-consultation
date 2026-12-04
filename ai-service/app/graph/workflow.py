"""LangGraph 五节点确定性医疗 RAG 状态图组装骨架。"""

from langgraph.graph import END, START, StateGraph
from langgraph.graph.state import CompiledStateGraph

from app.graph.nodes.generator import generator_node
from app.graph.nodes.grader import grader_node
from app.graph.nodes.guardrail import guardrail_node
from app.graph.nodes.retriever import retriever_node
from app.graph.nodes.rewriter import rewriter_node
from app.graph.state import ConsultGraphState


def build_consult_graph() -> CompiledStateGraph:
    """构建并编译医疗健康问诊与病历分析五节点状态图骨架。"""
    workflow = StateGraph(ConsultGraphState)

    workflow.add_node("guardrail", guardrail_node)
    workflow.add_node("rewriter", rewriter_node)
    workflow.add_node("retriever", retriever_node)
    workflow.add_node("grader", grader_node)
    workflow.add_node("generator", generator_node)

    # Phase 4.3 实现节点逻辑后，将在 guardrail / grader 处补充条件分支边
    workflow.add_edge(START, "guardrail")
    workflow.add_edge("guardrail", "rewriter")
    workflow.add_edge("rewriter", "retriever")
    workflow.add_edge("retriever", "grader")
    workflow.add_edge("grader", "generator")
    workflow.add_edge("generator", END)

    return workflow.compile()
