"""
LangGraph 医疗 RAG 纯 JSON 可序列化状态定义

@author xiaoqi
@date 2026-12-04
"""

from typing import Any, TypedDict


class ConsultGraphState(TypedDict, total=False):
    """
    问诊与病历分析图状态字典，仅保留本次请求必要的脱敏结构化字段

    @param user_id 内部审计关联用户标识
    @param session_type 会话模式（GENERAL_QA / SYMPTOM_ANALYSIS / RECORD_ANALYSIS）
    @param endpoint_mode 入口调用模式（consult / analyze_record）
    @param streaming 是否流式请求（仅流式请求上报阶段与正文增量）
    @param question 本次健康咨询正文
    @param history 最近多轮对话历史摘要
    @param profile_summary 已授权脱敏健康档案摘要
    @param library_docs 显式关联的健康资料列表
    @param uploaded_files 本次上传的临时附件元信息列表
    @param parsed_doc_contexts 经多模态解析或复用并按时间轴排序后的资料上下文列表
    @param parsed_file_contexts 经多模态解析后的临时附件上下文列表
    @param document_warnings 病历或附件解析过程中的安全护栏与提醒信息
    @param tool_observations 受限 ReAct 工具节点收集的脱敏观察摘要列表
    @param tool_trace 受限 ReAct 工具节点脱敏调用追踪列表
    @param is_urgent 是否触发急危重症安全护栏
    @param urgent_reason 急危重症护栏触发原因说明
    @param rewritten_query 改写后的医学检索查询词
    @param retrieval_attempts 已执行的检索尝试次数（用于限制 CRAG 最多扩展重检 1 次）
    @param crag_action Agentic CRAG 反思决策动作（expand / decompose / clarify / 空串）
    @param crag_thought 脱敏反思理由简述（仅内部追踪日志，不透传给前端正文）
    @param crag_sub_queries 反思产出的待检子查询列表（最多 2 条）
    @param crag_clarify_hint 判定为 clarify 时传递给生成节点的追问方向提示
    @param retrieval_candidates 混合检索原始候选片段列表（含排名与融合得分，供评测与监控追踪）
    @param retrieved_chunks 检索并筛选后的医学知识片段列表
    @param evidence_sufficient 检索证据是否充足标记
    @param insufficient_reason 证据不足时的提示原因
    @param error_degraded 检索阶段是否发生异常降级
    @param reply_type 单次回复类型（TEXT / CLARIFICATION / ANALYSIS / URGENT）
    @param answer_text 最终健康参考正文
    @param summary_card 结构化健康参考卡片字典（仅 ANALYSIS 场景填充，其余为 None）
    @param urgent_notice 独立紧急风险提示文案（仅 URGENT 场景填充）
    @param disclaimer 固定医疗安全免责声明
    @param quick_replies 供患者一键点击直接回复的快捷选项列表（最多 3 条）
    @param provider 实际执行提供方标识
    @param degraded 是否触发安全降级兜底
    @author xiaoqi
    @date 2026-12-04
    """

    # 请求输入态
    user_id: int
    session_type: str
    endpoint_mode: str
    streaming: bool
    question: str
    history: list[dict[str, str]]
    profile_summary: dict[str, Any] | None
    library_docs: list[dict[str, Any]]
    uploaded_files: list[dict[str, Any]]

    # 流水线中间态
    parsed_doc_contexts: list[dict[str, Any]]
    parsed_file_contexts: list[dict[str, Any]]
    document_warnings: list[str]
    tool_observations: list[dict[str, Any]]
    tool_trace: list[dict[str, Any]]
    is_urgent: bool
    urgent_reason: str
    rewritten_query: str
    retrieval_attempts: int
    crag_action: str
    crag_thought: str
    crag_sub_queries: list[str]
    crag_clarify_hint: str
    retrieval_candidates: list[dict[str, Any]]
    retrieved_chunks: list[dict[str, Any]]
    evidence_sufficient: bool
    insufficient_reason: str
    error_degraded: bool

    # 结构化输出态
    reply_type: str
    answer_text: str
    summary_card: dict[str, Any] | None
    urgent_notice: str
    disclaimer: str
    quick_replies: list[str]
    provider: str
    degraded: bool
