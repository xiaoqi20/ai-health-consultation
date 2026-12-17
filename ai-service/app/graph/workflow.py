"""
LangGraph 五节点确定性医疗 RAG 状态图组装与条件路由

@author xiaoqi
@date 2026-12-04
"""

from langgraph.graph import END, START, StateGraph
from langgraph.graph.state import CompiledStateGraph

from app.core.config import Settings
from app.graph.nodes.document_extractor import make_document_extractor_node
from app.graph.nodes.generator import make_generator_node
from app.graph.nodes.grader import make_grader_node
from app.graph.nodes.guardrail import guardrail_node
from app.graph.nodes.retriever import make_retriever_node
from app.graph.nodes.rewriter import make_rewriter_node
from app.graph.state import ConsultGraphState
from app.services.embeddings import EmbeddingService
from app.services.llm_client import LlmClientService
from app.services.medical_doc_parser import MedicalDocumentParser
from app.services.milvus_store import MilvusStore


def route_after_guardrail(state: ConsultGraphState) -> str:
    """
    急危重症拦截命中时直接短路进入紧急提示生成，否则继续常规检索改写

    @param state 当前问诊图状态字典
    @return 条件路由分支标识（urgent 或 continue）
    @author xiaoqi
    @date 2026-12-04
    """
    return "urgent" if state.get("is_urgent") else "continue"


def route_after_grader(state: ConsultGraphState) -> str:
    """
    根据检索证据充足性路由到对应生成语义标签

    @param state 当前问诊图状态字典
    @return 条件路由分支标识（sufficient 或 insufficient）
    @author xiaoqi
    @date 2026-12-04
    """
    return "sufficient" if state.get("evidence_sufficient") else "insufficient"


def build_consult_graph(
    milvus_store: MilvusStore | None = None,
    embedding_service: EmbeddingService | None = None,
    llm_client: LlmClientService | None = None,
    settings: Settings | None = None,
    medical_doc_parser: MedicalDocumentParser | None = None,
) -> CompiledStateGraph:
    """
    构建并编译六节点医疗健康问诊与病历分析 LangGraph 状态图

    @param milvus_store 向量存储与混合检索服务实例
    @param embedding_service 文本向量化服务实例
    @param llm_client 对话大模型客户端实例
    @param settings 全局运行时配置实例
    @param medical_doc_parser 病历与检验资料多模态解析引擎
    @return 已编译的可执行状态图对象
    @author xiaoqi
    @date 2026-12-04
    """
    # 1、声明状态类型并注册六个确定性业务节点
    workflow = StateGraph(ConsultGraphState)

    workflow.add_node("guardrail", guardrail_node)
    workflow.add_node(
        "document_extractor",
        make_document_extractor_node(medical_doc_parser=medical_doc_parser, settings=settings),
    )
    workflow.add_node("rewriter", make_rewriter_node(llm_client=llm_client, settings=settings))
    workflow.add_node(
        "retriever",
        make_retriever_node(
            embedding_service=embedding_service,
            milvus_store=milvus_store,
            settings=settings,
        ),
    )
    workflow.add_node("grader", make_grader_node(milvus_store=milvus_store))
    workflow.add_node("generator", make_generator_node(llm_client=llm_client, settings=settings))

    # 2、配置入口边、急危重症短路条件边及资料提取-改写-检索-评估-生成流转边
    workflow.add_edge(START, "guardrail")
    workflow.add_conditional_edges(
        "guardrail",
        route_after_guardrail,
        {
            "urgent": "generator",
            "continue": "document_extractor",
        },
    )
    workflow.add_edge("document_extractor", "rewriter")
    workflow.add_edge("rewriter", "retriever")
    workflow.add_edge("retriever", "grader")
    workflow.add_conditional_edges(
        "grader",
        route_after_grader,
        {
            "sufficient": "generator",
            "insufficient": "generator",
        },
    )
    workflow.add_edge("generator", END)

    # 3、编译并返回不可变状态图执行器
    return workflow.compile()
