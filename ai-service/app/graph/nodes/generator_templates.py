"""
生成节点引用溯源组装、上下文格式化与离线/降级合规模板响应

@author xiaoqi
@date 2026-12-20
"""

from typing import Any

from app.graph.nodes.generator_policy import (
    assess_record_readability,
    has_explicit_analysis_intent,
    has_personal_data_analysis_intent,
    is_simple_chitchat,
    is_simple_followup_after_analysis,
    is_symptom_info_sufficient,
)
from app.graph.nodes.generator_safety import HIGH_RISK_URGENT_NOTICE, STANDARD_DISCLAIMER
from app.graph.nodes.rewriter import has_meaningful_profile
from app.graph.state import ConsultGraphState
from app.schemas.consult import ConsultReference, ConsultSummaryCard


def build_profile_ref_title(profile: dict[str, Any]) -> str:
    """
    构造脱敏健康档案引用标题

    @param profile 已授权脱敏健康档案字典
    @return 档案参考来源展示标题
    @author xiaoqi
    @date 2026-12-04
    """
    tags: list[str] = []
    allergies = [str(item).strip() for item in (profile.get("allergies") or []) if item and str(item).strip()]
    chronics = [str(item).strip() for item in (profile.get("chronicDiseases") or profile.get("chronic_diseases") or []) if item and str(item).strip()]
    families = [str(item).strip() for item in (profile.get("familyHistories") or profile.get("family_histories") or []) if item and str(item).strip()]
    if allergies:
        tags.append(f"过敏史 {len(allergies)} 项")
    if chronics:
        tags.append(f"慢病史 {len(chronics)} 项")
    if families:
        tags.append(f"家族史 {len(families)} 项")
    if not tags:
        return "本人健康档案（已授权参考）"
    return f"本人健康档案（{'、'.join(tags)}）"


def collect_verified_references(state: ConsultGraphState) -> list[ConsultReference]:
    """
    严格基于本次实际授权资料、附件与筛选后的知识库切片构建引用溯源列表

    @param state 当前问诊图状态字典
    @return 去重并核验来源后的引用列表
    @author xiaoqi
    @date 2026-12-04
    """
    refs: list[ConsultReference] = []
    seen_knowledge_ids: set[int] = set()

    # 1、收集用户显式勾选的个人健康资料引用
    for doc in state.get("library_docs") or []:
        doc_id = doc.get("docId")
        title = str(doc.get("title") or "").strip()
        if title:
            refs.append(
                ConsultReference(
                    source_type="LIBRARY_DOC",
                    source_id=int(doc_id) if doc_id is not None else None,
                    title=title,
                )
            )

    # 2、收集本次上传的临时病历附件引用
    for file_item in state.get("uploaded_files") or []:
        file_id = file_item.get("fileId")
        file_name = str(file_item.get("fileName") or "").strip()
        if file_name:
            refs.append(
                ConsultReference(
                    source_type="UPLOAD_FILE",
                    source_id=int(file_id) if file_id is not None else None,
                    title=file_name,
                )
            )

    # 3、仅当用户授权且健康档案存在至少一项有效实质信息时追加档案引用
    profile = state.get("profile_summary")
    if isinstance(profile, dict) and has_meaningful_profile(profile):
        refs.append(
            ConsultReference(
                source_type="PROFILE",
                source_id=None,
                title=build_profile_ref_title(profile),
            )
        )

    # 4、追加经相关性评估筛选后的医学知识库引用并按文档标识去重
    for chunk in state.get("retrieved_chunks") or []:
        doc_id = chunk.get("doc_id")
        title = str(chunk.get("title") or "").strip()
        if not title or doc_id is None:
            continue
        int_doc_id = int(doc_id)
        if int_doc_id in seen_knowledge_ids:
            continue
        seen_knowledge_ids.add(int_doc_id)
        refs.append(
            ConsultReference(
                source_type="KNOWLEDGE",
                source_id=int_doc_id,
                title=title,
            )
        )

    return refs


def build_urgent_response(
    state: ConsultGraphState,
    provider_tag: str,
) -> dict[str, Any]:
    """
    构造急危重症安全护栏直出答复，独立输出醒目急诊警示而不强依赖分析卡片

    @param state 当前问诊图状态字典
    @param provider_tag 提供方标识字符串
    @return 完整急诊提醒输出字典
    @author xiaoqi
    @date 2026-12-04
    """
    reason = str(state.get("urgent_reason") or "检测到高风险急危重症信号").strip()
    answer_text = (
        f"您的描述中存在需要优先线下排查的风险信号（{reason}）。\n"
        "请避免独自等待、剧烈活动或自行驾车，建议立即前往附近医院急诊科，"
        "或直接拨打 120 获取专业医疗急救评估；等待或前往途中请尽量保持平卧或半卧位休息，"
        "条件允许时可携带既往病历及近期在服药物清单。"
    )
    return {
        "reply_type": "URGENT",
        "answer_text": answer_text,
        "summary_card": None,
        "urgent_notice": HIGH_RISK_URGENT_NOTICE,
        "disclaimer": STANDARD_DISCLAIMER,
        "quick_replies": [],
        "provider": provider_tag,
        "degraded": False,
    }


def format_history_context(history: list[dict[str, str]]) -> str:
    """
    格式化最近多轮对话摘要供提示词决策回复类型使用

    @param history 对话历史消息列表
    @return 可读多轮对话上下文字符串
    @author xiaoqi
    @date 2026-12-15
    """
    if not history:
        return "（本轮为首次提问，无历史对话）"
    lines: list[str] = []
    for item in history[-6:]:
        role = str(item.get("role") or "").strip().lower()
        role_label = "用户" if role == "user" else "AI助手"
        content = str(item.get("content") or "").strip()
        if content:
            lines.append(f"- {role_label}：{content[:200]}")
    return "\n".join(lines) if lines else "（本轮为首次提问，无历史对话）"


def format_retrieved_context(chunks: list[dict[str, Any]]) -> str:
    """
    将检索筛选后的医学片段格式化为可读上下文文本

    @param chunks 经评估筛选后的医学片段列表
    @return 拼接编号后的参考资料上下文文本
    @author xiaoqi
    @date 2026-12-04
    """
    if not chunks:
        return "（知识库中暂无与当前提问直接匹配的充分医学参考片段）"
    lines: list[str] = []
    for idx, chunk in enumerate(chunks, start=1):
        title = str(chunk.get("title") or "医学参考资料")
        section = str(chunk.get("section") or "正文")
        content = str(chunk.get("content") or "").strip()
        lines.append(f"[{idx}] 出处：{title}（章节：{section}）\n内容：{content}")
    return "\n\n".join(lines)


def format_library_docs(
    docs: list[dict[str, Any]],
    parsed_docs: list[dict[str, Any]] | None = None,
) -> str:
    """
    格式化用户关联的个人健康资料时间轴及提取摘要（受总上下文长度预算控制）

    @param docs 原始健康资料元信息列表
    @param parsed_docs 经过多模态提取或复用并按时间轴排好序的资料上下文列表
    @return 可读的资料清单与提取正文字符串
    @author xiaoqi
    @date 2026-12-04
    """
    source_docs = parsed_docs if parsed_docs else docs
    if not source_docs:
        return "未关联个人健康资料"

    max_per_doc_chars = 1200
    remaining_budget = 3600
    lines: list[str] = []
    for doc in source_docs:
        title = str(doc.get("title") or "未命名资料")
        label = str(doc.get("docTypeLabel") or "健康资料")
        timeline = str(doc.get("timelineLabel") or doc.get("visitDate") or "日期未标注")
        remark = str(doc.get("remark") or "无")
        header = f"- [{timeline}] {title}（分类：{label}，备注：{remark}）"
        lines.append(header)

        if doc.get("guardrailBlocked"):
            reason = str(doc.get("guardrailReason") or "检测到原始医学影像，已安全拦截未读片")
            lines.append(f"  [安全拦截] {reason}")
            continue

        extracted = str(doc.get("extractedText") or doc.get("ocrText") or "").strip()
        if extracted and remaining_budget > 0:
            allowed = min(max_per_doc_chars, remaining_budget)
            snippet = extracted[:allowed]
            if len(extracted) > allowed:
                snippet = snippet.rstrip() + "...(摘录已截断)"
            remaining_budget -= len(snippet)
            lines.append(f"  [提取内容（仅供核对参考，以医院纸质报告为准）]\n{snippet}")
        elif not extracted:
            lines.append("  （暂无原件正文摘录，仅引用资料元信息）")
    return "\n".join(lines)


def format_uploaded_files(
    files: list[dict[str, Any]],
    parsed_files: list[dict[str, Any]] | None = None,
) -> str:
    """
    格式化本次上传的临时病历附件元信息及实时多模态解析结果

    @param files 本次随问上传的附件元信息列表
    @param parsed_files 经过实时提取后的附件上下文列表
    @return 可读的附件清单与解析摘要字符串
    @author xiaoqi
    @date 2026-12-04
    """
    source_files = parsed_files if parsed_files else files
    if not source_files:
        return "本次未上传临时附件"

    max_per_file_chars = 1200
    remaining_budget = 2400
    lines: list[str] = []
    for item in source_files:
        file_name = str(item.get("fileName") or "未命名附件")
        file_type = str(item.get("fileType") or "未知")
        if item.get("guardrailBlocked"):
            reason = str(item.get("guardrailReason") or "检测到原始医学影像，已安全拦截未读片")
            lines.append(f"- {file_name}（类型：{file_type}；[安全拦截] {reason}）")
            continue

        extracted = str(item.get("extractedText") or "").strip()
        if extracted and not item.get("degraded") and remaining_budget > 0:
            allowed = min(max_per_file_chars, remaining_budget)
            snippet = extracted[:allowed]
            if len(extracted) > allowed:
                snippet = snippet.rstrip() + "...(摘录已截断)"
            remaining_budget -= len(snippet)
            lines.append(
                f"- {file_name}（类型：{file_type}；已提取原件参考内容，请结合纸质报告核对）\n{snippet}"
            )
        elif extracted:
            lines.append(f"- {file_name}（类型：{file_type}；{extracted[:300]}）")
        else:
            lines.append(f"- {file_name}（类型：{file_type}；未解析原件数值）")
    return "\n".join(lines)


def build_record_unavailable_response(
    status: str,
    reason: str,
    provider_tag: str,
    degraded: bool,
) -> dict[str, Any]:
    """
    构造病历资料缺失或无法读取时的诚实引导响应（不生成伪造或看似完整的分析卡片）

    @param status 资料可读性状态（MISSING / BLOCKED / UNREADABLE）
    @param reason 不可读原因说明
    @param provider_tag 提供方标识
    @param degraded 是否降级标记
    @return 仅包含引导正文与免责声明的响应字典
    @author xiaoqi
    @date 2026-12-15
    """
    if status == "MISSING":
        answer_text = (
            "当前尚未关联需要分析的病历或检查报告。\n"
            "请先点击左下角上传清晰的化验单、体检报告（支持 JPG/PNG/PDF），或从“健康资料库”中选择对应记录后再发送，我将为您梳理参考要点。"
        )
        reply_type = "CLARIFICATION"
    elif status == "BLOCKED":
        answer_text = (
            f"暂无法对当前资料生成病历分析卡片：{reason}\n"
            "建议您补充上传医院出具的文字检查报告单（或带结论文字页的 PDF），或携原片线下前往相关科室面诊。"
        )
        reply_type = "TEXT"
    else:
        answer_text = (
            f"本次上传的资料暂时无法识别有效内容（{reason}），为避免产生误导，暂不生成病历参考分析。\n"
            "建议您检查文件是否清晰、无严重反光或遮挡，重新拍摄上传文字版报告单或直接选择已保存的健康资料后重试。"
        )
        reply_type = "TEXT"

    return {
        "reply_type": reply_type,
        "answer_text": answer_text,
        "summary_card": None,
        "urgent_notice": "",
        "disclaimer": STANDARD_DISCLAIMER,
        "quick_replies": [],
        "provider": provider_tag,
        "degraded": degraded,
    }


def _format_tool_observations_block(tool_observations: list[dict[str, Any]] | None) -> str:
    """
    将只读工具收集到的成功脱敏观察摘要格式化为可读展示区块（无结果时返回空串）

    @param tool_observations 只读工具观察摘要列表
    @return 格式化后的中文提示块，无有效内容时返回空串
    @author xiaoqi
    @date 2026-12-20
    """
    if not tool_observations:
        return ""
    lines = [
        f"- {str(obs.get('summary') or '').strip()}"
        for obs in tool_observations
        if isinstance(obs, dict) and obs.get("ok") and str(obs.get("summary") or "").strip()
    ]
    if not lines:
        return ""
    return "【已结合只读工具实时查询】\n" + "\n".join(lines)


def build_text_template_reply(
    question: str,
    chunks: list[dict[str, Any]],
    evidence_sufficient: bool,
    profile: dict[str, Any] | None,
    provider_tag: str,
    tool_observations: list[dict[str, Any]] | None = None,
) -> dict[str, Any]:
    """
    构造普通健康科普、生活习惯或简单追问的纯对话回复（不附带健康参考分析卡片）

    @param question 用户提问正文
    @param chunks 筛选后的医学知识片段
    @param evidence_sufficient 知识证据是否充足
    @param profile 已授权脱敏档案摘要
    @param provider_tag 提供方标识
    @param tool_observations 只读工具观察摘要列表（可选）
    @return TEXT 类型响应字典
    @author xiaoqi
    @date 2026-12-15
    """
    short_question = question[:36] + ("..." if len(question) > 36 else "")
    parts: list[str] = [f"针对您咨询的“{short_question}”："]
    if evidence_sufficient and chunks:
        snippets = [
            f"据《{c.get('title')}》参考：{str(c.get('content') or '').strip()[:150]}"
            for c in chunks[:2]
            if c.get("content")
        ]
        parts.append("\n".join(snippets))
    else:
        parts.append("当前知识库暂无充分依据直接解答该问题，为避免误导，建议咨询专业医师或前往正规医院相关科室面诊评估。")

    if profile and profile.get("allergies"):
        allergies = "、".join(str(a) for a in profile["allergies"])
        parts.append(f"温馨提醒：您的健康档案记录有过敏史（{allergies}），日常饮食及用药时请注意核对成分与禁忌。")

    tool_block = _format_tool_observations_block(tool_observations)
    if tool_block:
        parts.append(tool_block)

    return {
        "reply_type": "TEXT",
        "answer_text": "\n".join(parts),
        "summary_card": None,
        "urgent_notice": "",
        "disclaimer": STANDARD_DISCLAIMER,
        "quick_replies": ["日常饮食和作息要注意什么？", "什么情况需要尽快去医院？"],
        "provider": provider_tag,
        "degraded": False,
    }


def build_template_response(
    state: ConsultGraphState,
    references: list[ConsultReference],
    provider_tag: str,
    degraded: bool,
) -> dict[str, Any]:
    """
    构造离线 Mock 或异常降级时的合规模板化健康参考输出，按会话意图严格区分回复类型

    @param state 当前问诊图状态字典
    @param references 已核验的引用溯源列表
    @param provider_tag 提供方标识字符串（mock 或 fallback）
    @param degraded 是否触发安全降级标记
    @return 完整合规的结构化响应字典
    @author xiaoqi
    @date 2026-12-04
    """
    question = str(state.get("question") or "").strip()
    session_type = str(state.get("session_type") or "GENERAL_QA").upper()
    is_record_mode = (
        session_type == "RECORD_ANALYSIS"
        or state.get("endpoint_mode") == "analyze_record"
    )
    history = list(state.get("history") or [])
    chunks = list(state.get("retrieved_chunks") or [])
    evidence_sufficient = bool(state.get("evidence_sufficient"))
    raw_profile = state.get("profile_summary")
    profile = raw_profile if isinstance(raw_profile, dict) and has_meaningful_profile(raw_profile) else None
    library_docs = list(state.get("library_docs") or [])
    parsed_docs = list(state.get("parsed_doc_contexts") or [])
    parsed_files = list(state.get("parsed_file_contexts") or [])

    # 1、异常降级路径：仅返回诚实的文本提示，绝不生成看似完整的分析卡片
    if degraded:
        return {
            "reply_type": "TEXT",
            "answer_text": (
                "当前智能分析服务暂不可用或响应超时，为避免提供不完整信息，本次暂未生成结构化健康分析。\n"
                "建议您稍后重试；如身体存在明显不适或持续加重，请及时前往医疗机构线下就诊。"
            ),
            "summary_card": None,
            "urgent_notice": "",
            "disclaimer": STANDARD_DISCLAIMER,
            "quick_replies": [],
            "provider": provider_tag,
            "degraded": True,
        }

    # 2、病历分析模式：前置检查资料可读性，缺失或解析失败时绝不出分析卡片
    if is_record_mode:
        record_status, record_reason = assess_record_readability(state)
        if record_status != "READABLE":
            return build_record_unavailable_response(record_status, record_reason, provider_tag, False)

        extracted_snippets = [
            f"《{item.get('title') or item.get('fileName') or '参考资料'}》提取摘要：{str(item.get('extractedText') or '').strip()[:260]}"
            for item in (parsed_docs + parsed_files)
            if not item.get("guardrailBlocked")
            and not item.get("degraded")
            and str(item.get("extractedText") or "").strip()
        ]
        parts: list[str] = [
            f"已围绕您提交的健康问题“{question[:36] + ('...' if len(question) > 36 else '')}”对关联资料完成参考梳理。"
        ]
        if library_docs:
            doc_names = "、".join(
                str(d.get("title") or "")
                for d in (parsed_docs if parsed_docs else library_docs)
                if d.get("title")
            )
            parts.append(f"已纳入个人健康资料（按检查时间由近及远参考）：{doc_names}。")
        if extracted_snippets:
            parts.append("原件提取关键内容（请对照纸质报告核对）：\n" + "\n".join(extracted_snippets[:3]))
        if evidence_sufficient and chunks:
            excerpt = str(chunks[0].get("content") or "").strip()[:140]
            parts.append(f"结合知识库参考（《{chunks[0].get('title')}》）：{excerpt}")

        focus_points = [
            "复诊时请按时间顺序携带完整化验单、影像胶片或电子报告原件供医生对比评估",
            "记录异常指标伴随的日常症状、用药清单及既往检查变化趋势",
        ]
        if any("[模糊待核对]" in s for s in extracted_snippets):
            focus_points.insert(0, "报告中存在模糊待核对项目，请务必对照医院纸质原件核对确认")
        if profile and profile.get("allergies"):
            allergies = "、".join(str(a) for a in profile["allergies"])
            focus_points.append(f"您档案中记录有过敏史（{allergies}），复诊或用药前请主动告知医生与药师")

        summary_card = ConsultSummaryCard(
            title="病历资料参考梳理",
            focus_points=focus_points[:4],
            references=references,
            next_step_actions=["NEARBY_HOSPITAL", "EXP_CONSULT"],
            visit_advice="涉及临界值或持续异常项目，建议预约对应专科门诊由接诊医生结合原件评估。",
            urgent_notice="",
        )
        return {
            "reply_type": "ANALYSIS",
            "answer_text": "\n".join(parts),
            "summary_card": summary_card.model_dump(),
            "urgent_notice": "",
            "disclaimer": STANDARD_DISCLAIMER,
            "quick_replies": ["复诊时需要携带哪些资料？", "哪些情况需要提前就医？"],
            "provider": provider_tag,
            "degraded": False,
        }

    # 3、普通日常交流/简单追问：无论哪种模式一律直接文本回复，不渲染卡片
    if is_simple_chitchat(question):
        return {
            "reply_type": "TEXT",
            "answer_text": "不客气，如果后续还有新的不适或检查报告需要整理，随时告诉我。",
            "summary_card": None,
            "urgent_notice": "",
            "disclaimer": STANDARD_DISCLAIMER,
            "quick_replies": [],
            "provider": provider_tag,
            "degraded": False,
        }

    # 4、判断症状分析或主动请求综合/个人数据分析是否满足输出卡片条件
    explicit_analysis = has_explicit_analysis_intent(question)
    personal_analysis = has_personal_data_analysis_intent(question, state)
    clarify_hint = str(state.get("crag_clarify_hint") or "").strip()
    if state.get("crag_action") == "clarify" and not explicit_analysis and not personal_analysis:
        focus_hint = clarify_hint or "不适持续时间、具体部位以及是否伴随其他症状"
        return {
            "reply_type": "CLARIFICATION",
            "answer_text": (
                "目前信息还不够具体，暂时无法给出有针对性的参考，想先进一步了解：\n"
                f"1. {focus_hint}\n"
                "2. 这些情况是最近新出现的，还是之前也反复出现过？"
            ),
            "summary_card": None,
            "urgent_notice": "",
            "disclaimer": STANDARD_DISCLAIMER,
            "quick_replies": ["症状已经持续两三天", "伴随轻微乏力或不适", "之前没有类似情况"],
            "provider": provider_tag,
            "degraded": False,
        }

    if session_type == "SYMPTOM_ANALYSIS":
        if is_simple_followup_after_analysis(question, history):
            return build_text_template_reply(question, chunks, evidence_sufficient, profile, provider_tag)
        if not is_symptom_info_sufficient(question, history) and not explicit_analysis:
            clarify_text = (
                "为了更准确地帮您梳理当前症状，想先进一步了解以下情况：\n"
                "1. 这个不适是从什么时候开始的？持续还是阵发？\n"
                "2. 具体是哪个部位不舒服，程度如何？\n"
                "3. 是否伴随发热、头晕、恶心、咳嗽等其他表现或明显诱因？"
            )
            return {
                "reply_type": "CLARIFICATION",
                "answer_text": clarify_text,
                "summary_card": None,
                "urgent_notice": "",
                "disclaimer": STANDARD_DISCLAIMER,
                "quick_replies": [
                    "持续两三天了，阵发加重",
                    "部位比较固定，休息后无明显缓解",
                    "暂时没有发热或恶心等伴随症状",
                ],
                "provider": provider_tag,
                "degraded": False,
            }
        should_emit_analysis = True
    else:
        # GENERAL_QA：默认纯对话回复，仅明确请求综合分析或结合个人资料/档案分析且有依据时输出卡片
        should_emit_analysis = explicit_analysis or personal_analysis

    tool_observations = state.get("tool_observations")
    if not should_emit_analysis:
        return build_text_template_reply(
            question, chunks, evidence_sufficient, profile, provider_tag, tool_observations
        )

    # 5、输出阶段性结构化健康参考分析卡片（仅在有分析价值时输出，且无红色紧急提示）
    parts = [f"根据您目前提供的信息，为您梳理了以下健康参考内容（围绕“{question[:32] + ('...' if len(question) > 32 else '')}”）。"]
    focus_points = []
    if evidence_sufficient and chunks:
        first_title = str(chunks[0].get("title") or "医学科普参考")
        snippets = [
            f"《{c.get('title')}》提示：{str(c.get('content') or '').strip()[:130]}"
            for c in chunks[:2]
            if c.get("content")
        ]
        parts.append("结合医学知识库参考信息：\n" + "\n".join(snippets))
        focus_points.append(f"优先关注《{first_title}》中提到的日常监测与护理要点")
    else:
        parts.append("当前知识库中直接匹配片段有限，建议结合自身症状变化记录并在必要时向专业医师面诊确认。")
        focus_points.append("记录具体症状发生时间、变化规律及伴随表现，便于就医时向医生准确描述")

    tool_block = _format_tool_observations_block(tool_observations)
    if tool_block:
        parts.append(tool_block)

    if profile and profile.get("allergies"):
        allergies = "、".join(str(a) for a in profile["allergies"])
        parts.append(f"特别提示：您的健康档案记录有过敏史（{allergies}），用药前请主动告知医生与药师。")
        focus_points.append(f"核对药品说明书成分与禁忌，注意避开已知过敏原（{allergies}）")
    if profile and profile.get("chronicDiseases"):
        chronic = "、".join(str(c) for c in profile["chronicDiseases"])
        focus_points.append(f"档案记录有慢病史（{chronic}），日常波动建议持续记录并在复诊时反馈")
    if len(focus_points) < 2:
        focus_points.append("注意休息与合理补水，避免自行叠加多种对症药物")

    need_medical_guidance = session_type == "SYMPTOM_ANALYSIS" or explicit_analysis
    next_actions = ["NEARBY_HOSPITAL", "EXP_CONSULT"] if need_medical_guidance else ["EXP_CONSULT"]
    visit_advice = (
        "如症状持续超过 3 天未见好转或反复加重，建议预约相关科室面诊评估。"
        if need_medical_guidance
        else ""
    )

    summary_card = ConsultSummaryCard(
        title="健康参考分析",
        focus_points=focus_points[:4],
        references=references,
        next_step_actions=next_actions,
        visit_advice=visit_advice,
        urgent_notice="",
    )
    return {
        "reply_type": "ANALYSIS",
        "answer_text": "\n".join(parts),
        "summary_card": summary_card.model_dump(),
        "urgent_notice": "",
        "disclaimer": STANDARD_DISCLAIMER,
        "quick_replies": ["日常饮食和作息要注意什么？", "什么情况需要尽快去医院？"],
        "provider": provider_tag,
        "degraded": False,
    }
