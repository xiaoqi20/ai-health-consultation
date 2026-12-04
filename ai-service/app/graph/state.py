"""LangGraph 医疗 RAG 纯 JSON 可序列化状态定义骨架。"""

from typing import Any, TypedDict


class ConsultGraphState(TypedDict, total=False):
    """问诊与病历分析图状态字典，仅保留本次请求必要的脱敏结构化字段。"""

    # 请求输入态
    user_id: int
    session_type: str
    question: str
    history: list[dict[str, str]]
    profile_summary: dict[str, Any] | None
    library_docs: list[dict[str, Any]]
    uploaded_files: list[dict[str, Any]]

    # 流水线中间态
    is_urgent: bool
    urgent_reason: str
    rewritten_query: str
    retrieved_chunks: list[dict[str, Any]]
    evidence_sufficient: bool

    # 结构化输出态
    answer_text: str
    summary_card: dict[str, Any]
    disclaimer: str
    provider: str
    degraded: bool
