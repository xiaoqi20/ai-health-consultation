"""
LangGraph 七节点确定性医疗 RAG 状态图组装与条件路由（含受限 Agentic CRAG 反思决策）

@author xiaoqi
@date 2026-12-04
"""

from collections.abc import Callable

from langgraph.graph import END, START, StateGraph
from langgraph.graph.state import CompiledStateGraph

from app.core.config import Settings
from app.graph.nodes.crag_reflector import (
    make_crag_reflector_node,
    route_after_crag_reflector,
    split_compound_medical_query,
)
from app.graph.nodes.document_extractor import make_document_extractor_node
from app.graph.nodes.generator import make_generator_node
from app.graph.nodes.generator_policy import is_simple_chitchat
from app.graph.nodes.grader import make_grader_node
from app.graph.nodes.guardrail import guardrail_node
from app.graph.nodes.health_tool_agent import (
    make_health_tool_agent_node,
    should_invoke_health_tools,
)
from app.graph.nodes.retriever import make_retriever_node
from app.graph.nodes.rewriter import expand_colloquial_medical_query, make_rewriter_node
from app.graph.state import ConsultGraphState
from app.services.backend_context_client import BackendContextClient
from app.services.embeddings import EmbeddingService
from app.services.llm_client import LlmClientService
from app.services.medical_doc_parser import MedicalDocumentParser
from app.services.milvus_store import MilvusStore
from app.services.reranker import RerankerService

# 单次问诊最大检索尝试次数硬上限（首轮 1 次 + 最多 CRAG 扩展重检 1 次）
MAX_RETRIEVAL_ATTEMPTS = 2


def route_after_guardrail(state: ConsultGraphState) -> str:
    """
    急危重症拦截命中时直接短路进入紧急提示生成，否则继续常规检索改写

    @param state 当前问诊图状态字典
    @return 条件路由分支标识（urgent 或 continue）
    @author xiaoqi
    @date 2026-12-04
    """
    return "urgent" if state.get("is_urgent") else "continue"


def make_route_after_grader(
    llm_client: LlmClientService | None = None,
) -> Callable[[ConsultGraphState], str]:
    """
    构造证据相关性评估后的条件路由函数：证据不足且具备反思空间时进入受限 CRAG 反思节点

    @param llm_client 对话大模型客户端实例（用于判断是否支持在线反思决策）
    @return 条件路由函数（返回 sufficient / reflect / insufficient）
    @author xiaoqi
    @date 2026-12-20
    """

    def _route(state: ConsultGraphState) -> str:
        """
        判定评估后流向：充足直通生成，未达次数上限且可扩检/拆解/反思则进入反思节点

        @param state 当前问诊图状态字典
        @return 条件路由分支标识（sufficient / reflect / insufficient）
        @author xiaoqi
        @date 2026-12-20
        """
        if state.get("evidence_sufficient"):
            return "sufficient"
        if state.get("error_degraded"):
            return "insufficient"
        if int(state.get("retrieval_attempts") or 0) >= MAX_RETRIEVAL_ATTEMPTS:
            return "insufficient"

        question = str(state.get("question") or "").strip()
        if is_simple_chitchat(question):
            return "insufficient"

        base_query = str(state.get("rewritten_query") or question).strip()
        can_dict_expand = expand_colloquial_medical_query(base_query) != base_query
        can_compound_split = bool(split_compound_medical_query(question))
        can_llm_reflect = llm_client is not None and llm_client.is_ready
        if can_dict_expand or can_compound_split or can_llm_reflect:
            return "reflect"
        return "insufficient"

    return _route


def route_after_grader(state: ConsultGraphState) -> str:
    """
    兼容默认无参调用的评估后条件路由函数

    @param state 当前问诊图状态字典
    @return 条件路由分支标识（sufficient / reflect / insufficient）
    @author xiaoqi
    @date 2026-12-04
    """
    return make_route_after_grader()(state)


def make_route_after_document_extractor(
    backend_context_client: BackendContextClient | None = None,
) -> Callable[[ConsultGraphState], str]:
    """
    构造资料抽取后的快慢路径分流函数：仅涉及个人近况/用药/历史报告/医院推荐且后端客户端就绪时进入工具 ReAct

    @param backend_context_client Java 后端只读上下文客户端
    @return 条件路由函数（返回 tool_agent 或 rewriter）
    @author xiaoqi
    @date 2026-12-20
    """

    def _route(state: ConsultGraphState) -> str:
        """
        判定是否进入受限只读工具调度节点

        @param state 当前问诊图状态字典
        @return 分支标识（tool_agent 或 rewriter）
        @author xiaoqi
        @date 2026-12-20
        """
        if (
            backend_context_client is not None
            and backend_context_client.is_ready
            and should_invoke_health_tools(state)
        ):
            return "tool_agent"
        return "rewriter"

    return _route


def build_consult_graph(
    milvus_store: MilvusStore | None = None,
    embedding_service: EmbeddingService | None = None,
    llm_client: LlmClientService | None = None,
    settings: Settings | None = None,
    medical_doc_parser: MedicalDocumentParser | None = None,
    reranker_service: RerankerService | None = None,
    backend_context_client: BackendContextClient | None = None,
) -> CompiledStateGraph:
    """
    构建并编译医疗健康问诊与病历分析 LangGraph 状态图（含受限工具 ReAct 与 Agentic CRAG 反思）

    @param milvus_store 向量存储与混合检索服务实例
    @param embedding_service 文本向量化服务实例
    @param llm_client 对话大模型客户端实例
    @param settings 全局运行时配置实例
    @param medical_doc_parser 病历与检验资料多模态解析引擎
    @param reranker_service 轻量语义重排服务实例（可选）
    @param backend_context_client Java 后端只读上下文回调客户端（可选）
    @return 已编译的可执行状态图对象
    @author xiaoqi
    @date 2026-12-04
    """
    # 1、声明状态类型并注册确定性业务节点、受限只读工具 ReAct 节点及 CRAG 反思节点
    workflow = StateGraph(ConsultGraphState)

    workflow.add_node("guardrail", guardrail_node)
    workflow.add_node(
        "document_extractor",
        make_document_extractor_node(medical_doc_parser=medical_doc_parser, settings=settings),
    )
    # ponytail: 当前仅开放只读业务工具；写操作（如新增用药提醒）后续必须走 Human-in-the-Loop 确认卡片
    workflow.add_node(
        "health_tool_agent",
        make_health_tool_agent_node(
            backend_context_client=backend_context_client,
            llm_client=llm_client,
            settings=settings,
        ),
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
    workflow.add_node(
        "grader",
        make_grader_node(
            milvus_store=milvus_store,
            reranker=reranker_service,
            settings=settings,
        ),
    )
    # ponytail: 硬上限 1 轮反思（max_attempts=2），后续接入个人健康只读 Tool 时再演进为受限 ReAct 子图
    workflow.add_node("crag_reflector", make_crag_reflector_node(llm_client=llm_client, settings=settings))
    workflow.add_node("generator", make_generator_node(llm_client=llm_client, settings=settings))

    # 2、配置入口边、急危重症短路条件边、快慢路径工具分流边及含受限反思决策的检索-评估-生成流转边
    workflow.add_edge(START, "guardrail")
    workflow.add_conditional_edges(
        "guardrail",
        route_after_guardrail,
        {
            "urgent": "generator",
            "continue": "document_extractor",
        },
    )
    workflow.add_conditional_edges(
        "document_extractor",
        make_route_after_document_extractor(backend_context_client=backend_context_client),
        {
            "tool_agent": "health_tool_agent",
            "rewriter": "rewriter",
        },
    )
    workflow.add_edge("health_tool_agent", "rewriter")
    workflow.add_edge("rewriter", "retriever")
    workflow.add_edge("retriever", "grader")
    workflow.add_conditional_edges(
        "grader",
        make_route_after_grader(llm_client=llm_client),
        {
            "sufficient": "generator",
            "reflect": "crag_reflector",
            "insufficient": "generator",
        },
    )
    workflow.add_conditional_edges(
        "crag_reflector",
        route_after_crag_reflector,
        {
            "search": "retriever",
            "generate": "generator",
        },
    )
    workflow.add_edge("generator", END)

    # 3、编译并返回不可变状态图执行器
    return workflow.compile()
