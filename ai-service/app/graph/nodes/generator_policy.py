"""
生成节点回复类型意图判定、病历可读性门禁与分析卡片防滥用策略

@author xiaoqi
@date 2026-12-20
"""

from app.graph.nodes.rewriter import has_meaningful_profile
from app.graph.state import ConsultGraphState

# 明确请求综合/结构化分析的意图关键词
_EXPLICIT_ANALYSIS_MARKERS = (
    "综合分析",
    "全面分析",
    "帮我分析",
    "系统分析",
    "分析一下",
    "梳理一下",
    "帮我梳理",
    "重新总结",
    "整理成建议",
    "评估一下",
)

# 请求结合个人健康数据/档案分析的提示词
_PERSONAL_DATA_MARKERS = (
    "血压",
    "血糖",
    "血脂",
    "心率",
    "体温",
    "档案",
    "慢病",
    "病史",
    "体检",
    "指标",
    "记录",
    "最近一周",
    "近期数据",
)

# 简单日常交流/寒暄短句集合
_CHITCHAT_MARKERS = (
    "谢谢",
    "好的",
    "明白了",
    "知道了",
    "收到",
    "嗯嗯",
    "辛苦了",
    "你好",
    "您好",
)

# 症状描述相对充分的细节维度特征词（持续时间/频次/部位/伴随情况/测量值）
_SYMPTOM_DETAIL_MARKERS = (
    "天",
    "周",
    "月",
    "小时",
    "分钟",
    "开始",
    "持续",
    "反复",
    "左",
    "右",
    "太阳穴",
    "前额",
    "后脑",
    "阵发",
    "闷痛",
    "刺痛",
    "胀痛",
    "伴有",
    "伴随",
    "同时",
    "还",
    "发烧",
    "发热",
    "恶心",
    "呕吐",
    "头晕",
    "咳嗽",
    "度",
    "℃",
    "mmhg",
    "mmol",
)

# 常见普通科普或概念解释句式（无明确综合分析诉求时优先直接文本解答）
_GENERAL_SCIENCE_MARKERS = (
    "可以吃",
    "能吃吗",
    "能不能吃",
    "好吗",
    "好不好",
    "什么是",
    "啥是",
    "是什么",
    "怎么读",
    "怎么测",
    "有什么规范",
    "有什么讲究",
    "区别",
    "作用",
    "原理",
    "吗",
    "呢",
)


def is_simple_chitchat(question: str) -> bool:
    """
    判断当前输入是否属于简单礼貌交流、道谢或短确认

    @param question 用户本次提问文本
    @return True 表示普通寒暄/确认
    @author xiaoqi
    @date 2026-12-15
    """
    cleaned = question.strip(" 。，！？!?~～")
    if not cleaned:
        return True
    if len(cleaned) <= 12 and any(marker in cleaned for marker in _CHITCHAT_MARKERS):
        return True
    return False


def has_explicit_analysis_intent(question: str) -> bool:
    """
    判断用户是否主动请求综合分析、系统梳理或重新总结

    @param question 用户本次提问文本
    @return True 表示存在明确结构化分析请求
    @author xiaoqi
    @date 2026-12-15
    """
    return any(marker in question for marker in _EXPLICIT_ANALYSIS_MARKERS)


def has_personal_data_analysis_intent(question: str, state: ConsultGraphState) -> bool:
    """
    判断是否属于结合已授权健康档案或明确关联资料进行的个人数据分析诉求

    @param question 用户本次提问文本
    @param state 当前问诊图状态
    @return True 表示具备有效个人上下文且请求结合个人情况分析
    @author xiaoqi
    @date 2026-12-15
    """
    raw_profile = state.get("profile_summary")
    has_profile = isinstance(raw_profile, dict) and has_meaningful_profile(raw_profile)
    has_docs = bool(state.get("library_docs") or state.get("uploaded_files"))
    if not has_profile and not has_docs:
        return False
    if has_docs:
        return True
    return any(marker in question for marker in _PERSONAL_DATA_MARKERS)


def is_symptom_info_sufficient(question: str, history: list[dict[str, str]]) -> bool:
    """
    评估症状分析场景下用户已描述的信息是否足以形成阶段性健康参考分析卡片

    @param question 本轮用户提问
    @param history 最近对话历史
    @return True 表示症状信息相对充分（含持续时间/部位/伴随等至少两个细节或经过追问补充）
    @author xiaoqi
    @date 2026-12-15
    """
    user_turns = [
        str(item.get("content") or "").strip()
        for item in history
        if str(item.get("role") or "").strip().lower() == "user"
        and str(item.get("content") or "").strip()
    ]
    combined = " ".join([*user_turns, question]).strip()
    lowered = combined.lower()
    detail_hits = sum(1 for marker in _SYMPTOM_DETAIL_MARKERS if marker in lowered)

    # 经过一轮及以上追问并补充了新细节，或单轮已包含至少 2 类具体维度/较长详述时认定充分
    if len(user_turns) >= 1 and (detail_hits >= 1 or len(question.strip()) >= 12):
        return True
    if detail_hits >= 2 or len(question.strip()) >= 28:
        return True
    return False


def is_simple_followup_after_analysis(question: str, history: list[dict[str, str]]) -> bool:
    """
    判断是否处于已有充分问答后的轻量追问（如问单一食物或护理小细节），应回归普通气泡避免重复刷卡

    @param question 本轮提问
    @param history 最近历史对话
    @return True 表示轻量追问，不应重复输出整张分析卡片
    @author xiaoqi
    @date 2026-12-15
    """
    if not history or has_explicit_analysis_intent(question):
        return False
    if is_simple_chitchat(question):
        return True
    if len(question.strip()) <= 16 and any(m in question for m in ("那", "吗", "呢", "能吃", "可以")):
        return True
    return False


def assess_record_readability(state: ConsultGraphState) -> tuple[str, str]:
    """
    评估病历分析模式下资料是否已提供且可成功读取

    @param state 当前问诊图状态
    @return (状态码 MISSING / READABLE / BLOCKED / UNREADABLE, 原因说明)
    @author xiaoqi
    @date 2026-12-15
    """
    library_docs = list(state.get("library_docs") or [])
    uploaded_files = list(state.get("uploaded_files") or [])
    if not library_docs and not uploaded_files:
        return ("MISSING", "尚未关联健康资料或上传检查报告")

    parsed_docs = list(state.get("parsed_doc_contexts") or [])
    parsed_files = list(state.get("parsed_file_contexts") or [])
    items = parsed_docs + parsed_files

    # 1、只要有任意一份成功提取出实质内容的资料/附件，即可展开参考梳理
    has_readable_extract = any(
        not item.get("guardrailBlocked")
        and not item.get("degraded")
        and str(item.get("extractedText") or "").strip()
        for item in items
    )
    if has_readable_extract:
        return ("READABLE", "")

    # 2、检查是否触发原始医学影像安全拦截
    blocked_reasons = [
        str(item.get("guardrailReason") or "").strip()
        for item in items
        if item.get("guardrailBlocked")
    ]
    if blocked_reasons:
        return (
            "BLOCKED",
            blocked_reasons[0] or "检测到原始医学影像（如 CT/MRI/X 光原片），系统不直接读片，请上传文字检查报告单。",
        )

    # 3、无附件且非解析失败的纯元信息资料（带有效备注/预解析摘要），允许结合标题与备注梳理
    doc_candidates = parsed_docs if parsed_docs else library_docs
    has_meaningful_doc_remark = bool(doc_candidates) and not uploaded_files and all(
        str(d.get("remark") or "").strip() for d in doc_candidates
    ) and not any(d.get("degraded") and d.get("extractSource") != "METADATA_ONLY" for d in doc_candidates)
    if has_meaningful_doc_remark:
        return ("READABLE", "")

    # 4、存在上传附件或资料解析失败/无法识别内容
    warnings = [str(w).strip() for w in (state.get("document_warnings") or []) if str(w).strip()]
    reason = warnings[0] if warnings else "未能从上传的报告或图片中识别出有效文字或检验指标，请重新上传清晰的文字检查报告或 PDF 原件。"
    return ("UNREADABLE", reason)


def should_allow_llm_analysis_card(
    state: ConsultGraphState,
    llm_reply_type: str,
    llm_focus_points: list[str],
) -> bool:
    """
    对在线大模型返回的 reply_type 做确定性防滥用校准，防止普通饮食科普或寒暄误出分析卡片

    @param state 当前问诊图状态
    @param llm_reply_type 大模型输出的 reply_type
    @param llm_focus_points 大模型输出的建议条目
    @return True 表示允许展示结构化分析卡片，False 表示降为 TEXT
    @author xiaoqi
    @date 2026-12-15
    """
    if llm_reply_type != "ANALYSIS":
        return False

    question = str(state.get("question") or "").strip()
    session_type = str(state.get("session_type") or "GENERAL_QA").upper()
    history = list(state.get("history") or [])

    if is_simple_chitchat(question):
        return False
    if session_type == "RECORD_ANALYSIS" or state.get("endpoint_mode") == "analyze_record":
        return True
    if has_explicit_analysis_intent(question):
        return True
    if has_personal_data_analysis_intent(question, state):
        return True
    if session_type == "SYMPTOM_ANALYSIS":
        return is_symptom_info_sufficient(question, history) and not is_simple_followup_after_analysis(question, history)

    # GENERAL_QA 模式下，普通科普句式或未主动要求分析时不展示卡片
    if any(marker in question for marker in _GENERAL_SCIENCE_MARKERS):
        return False
    return bool(llm_focus_points) and is_symptom_info_sufficient(question, history)
