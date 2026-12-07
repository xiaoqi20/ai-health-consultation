"""
结构化健康参考生成节点，严格保证引用溯源真实性、无确诊结论与安全免责声明

@author xiaoqi
@date 2026-12-04
"""

from collections.abc import Awaitable, Callable
from typing import Any

from pydantic import BaseModel, Field

from app.core.config import Settings
from app.core.logging import get_logger
from app.graph.nodes.rewriter import format_profile_summary, has_meaningful_profile
from app.graph.state import ConsultGraphState
from app.prompts import load_prompt
from app.schemas.consult import ConsultReference, ConsultSummaryCard
from app.services.llm_client import LlmClientService

# 生成节点模块日志记录器
logger = get_logger(__name__)

# 统一医疗安全免责声明（与 Java 网关口径保持严格一致）
STANDARD_DISCLAIMER = "以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。"

# 默认进一步就医引导动作编码列表
DEFAULT_NEXT_STEP_ACTIONS = ["NEARBY_HOSPITAL", "EXP_CONSULT"]

# 常规场景线下就医提示语
DEFAULT_URGENT_NOTICE = "若出现持续高热、胸痛、呼吸困难或意识异常，请立即线下急诊就医。"

# 急危重症护栏触发时的醒目急诊警示语
HIGH_RISK_URGENT_NOTICE = "检测到急危重症风险提示词，请立即前往附近医院急诊或拨打 120 急救！"


class LlmConsultOutput(BaseModel):
    """
    大模型结构化输出约束模型

    @param answer_text 健康参考正文，不得包含临床确诊或处方剂量
    @param focus_points 重点关注方向要点列表
    @param urgent_notice 线下就医提示语
    @author xiaoqi
    @date 2026-12-04
    """

    answer_text: str = Field(..., min_length=1, description="健康参考正文，不得包含临床确诊或处方剂量")
    focus_points: list[str] = Field(default_factory=list, description="3~4 条重点关注要点")
    urgent_notice: str = Field(default=DEFAULT_URGENT_NOTICE, description="线下就医提示语")


def _build_profile_ref_title(profile: dict[str, Any]) -> str:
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


def _collect_verified_references(state: ConsultGraphState) -> list[ConsultReference]:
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
                title=_build_profile_ref_title(profile),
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


def _build_urgent_response(
    state: ConsultGraphState,
    references: list[ConsultReference],
    provider_tag: str,
) -> dict[str, Any]:
    """
    构造急危重症安全护栏直出答复，直接引导急诊就医

    @param state 当前问诊图状态字典
    @param references 已核验的引用溯源列表
    @param provider_tag 提供方标识字符串
    @return 完整急诊提醒输出字典
    @author xiaoqi
    @date 2026-12-04
    """
    reason = str(state.get("urgent_reason") or "检测到高风险急危重症信号").strip()
    answer_text = (
        f"您的描述中存在需要优先线下排查的风险信号（{reason}）。"
        "请避免独自等待、剧烈活动或自行驾车，建议立即前往附近医院急诊科，"
        "或直接拨打 120 获取专业医疗急救评估。"
    )
    summary_card = ConsultSummaryCard(
        title="紧急线下就医提醒",
        focus_points=[
            "出现胸痛、呼吸困难、意识异常、抽搐或持续高热等信号时请立即急诊就医",
            "等待或前往医院途中尽量保持平卧或半卧位休息，保持呼吸道通畅",
            "条件允许时携带本人既往病历及近期在服药物清单供接诊医生参考",
        ],
        references=references,
        next_step_actions=DEFAULT_NEXT_STEP_ACTIONS,
        urgent_notice=HIGH_RISK_URGENT_NOTICE,
    )
    return {
        "answer_text": answer_text,
        "summary_card": summary_card.model_dump(),
        "disclaimer": STANDARD_DISCLAIMER,
        "provider": provider_tag,
        "degraded": False,
    }


def _format_retrieved_context(chunks: list[dict[str, Any]]) -> str:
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


def _format_library_docs(docs: list[dict[str, Any]]) -> str:
    """
    格式化用户关联的个人健康资料元信息

    @param docs 用户显式关联的健康资料元信息列表
    @return 可读的资料清单字符串
    @author xiaoqi
    @date 2026-12-04
    """
    if not docs:
        return "未关联个人健康资料"
    lines: list[str] = []
    for doc in docs:
        title = str(doc.get("title") or "未命名资料")
        label = str(doc.get("docTypeLabel") or "健康资料")
        visit_date = str(doc.get("visitDate") or "日期未标注")
        remark = str(doc.get("remark") or "无")
        lines.append(f"- {title}（分类：{label}，日期：{visit_date}，说明：{remark}）")
    return "\n".join(lines)


def _format_uploaded_files(files: list[dict[str, Any]]) -> str:
    """
    格式化本次上传的临时病历附件元信息

    @param files 本次随问上传的附件元信息列表
    @return 可读的附件清单字符串
    @author xiaoqi
    @date 2026-12-04
    """
    if not files:
        return "本次未上传临时附件"
    return "\n".join(
        f"- {item.get('fileName', '未命名附件')}（类型：{item.get('fileType') or '未知'}；未解析原件数值）"
        for item in files
    )


def _build_template_response(
    state: ConsultGraphState,
    references: list[ConsultReference],
    provider_tag: str,
    degraded: bool,
) -> dict[str, Any]:
    """
    构造离线 Mock 或异常降级时的合规模板化健康参考输出

    @param state 当前问诊图状态字典
    @param references 已核验的引用溯源列表
    @param provider_tag 提供方标识字符串（mock 或 fallback）
    @param degraded 是否触发安全降级标记
    @return 完整合规的结构化响应字典
    @author xiaoqi
    @date 2026-12-04
    """
    question = str(state.get("question") or "").strip()
    is_record_mode = (
        state.get("session_type") == "RECORD_ANALYSIS"
        or state.get("endpoint_mode") == "analyze_record"
    )
    chunks = list(state.get("retrieved_chunks") or [])
    evidence_sufficient = bool(state.get("evidence_sufficient"))
    raw_profile = state.get("profile_summary")
    profile = raw_profile if isinstance(raw_profile, dict) and has_meaningful_profile(raw_profile) else None
    library_docs = list(state.get("library_docs") or [])
    uploaded_files = list(state.get("uploaded_files") or [])

    short_question = question[:36] + ("..." if len(question) > 36 else "")
    parts: list[str] = []
    focus_points: list[str] = []

    if is_record_mode:
        # 1、病历参考分析分支：围绕资料与附件元信息梳理，不猜测未解析检验值
        card_title = "病历资料参考梳理"
        parts.append(f"已围绕您提交的健康问题“{short_question}”对关联资料进行参考梳理。")
        if library_docs:
            doc_names = "、".join(str(d.get("title") or "") for d in library_docs if d.get("title"))
            parts.append(f"已纳入个人健康资料：{doc_names}。")
        if uploaded_files:
            file_names = "、".join(str(f.get("fileName") or "") for f in uploaded_files if f.get("fileName"))
            parts.append(
                f"已登记本次上传附件（{file_names}），因当前仅关联附件元信息而未对检验原件做临床阅片，"
                "具体指标数值与影像结论需由接诊医生结合原件评估。"
            )
        if evidence_sufficient and chunks:
            excerpt = str(chunks[0].get("content") or "").strip()[:140]
            parts.append(f"结合知识库参考（《{chunks[0].get('title')}》）：{excerpt}")
        elif not library_docs and not uploaded_files:
            parts.append("当前未检测到关联病历或上传附件，建议先完善资料记录或携报告原件线下复诊。")

        focus_points.extend(
            [
                "复诊时请按时间顺序携带完整化验单、影像胶片或电子报告原件供医生对比评估",
                "记录异常指标伴随的日常症状、用药清单及既往检查变化趋势",
                "涉及临界值或持续异常项目，建议预约对应专科门诊明确后续复查周期",
            ]
        )
    else:
        # 2、常规健康问答分支：基于检索证据充足性与脱敏档案组装科普参考与注意事项
        card_title = "健康参考分析"
        parts.append(f"已收到您的健康咨询“{short_question}”。")
        if evidence_sufficient and chunks:
            first_title = str(chunks[0].get("title") or "医学科普参考")
            snippets = [
                f"《{c.get('title')}》提示：{str(c.get('content') or '').strip()[:130]}"
                for c in chunks[:2]
                if c.get("content")
            ]
            parts.append("结合医学知识库参考信息为您梳理如下：\n" + "\n".join(snippets))
            focus_points.append(f"优先关注《{first_title}》中提到的日常监测与护理要点")
        else:
            parts.append(
                "当前知识库暂无充分依据直接解答该问题，为避免误导，建议咨询专业医师或前往正规医院相关科室面诊评估。"
            )
            focus_points.append("当前知识库依据有限，建议记录具体症状持续时间并向专业医师当面咨询")

        if profile and profile.get("allergies"):
            allergies = "、".join(str(a) for a in profile["allergies"])
            parts.append(f"特别提示：您的健康档案记录有过敏史（{allergies}），就医或核对药物时请务必主动告知医生。")
            focus_points.append(f"核对药品说明书成分与禁忌，注意避开已知过敏原（{allergies}）")
        else:
            focus_points.append("如考虑使用非处方对症药物，请先核对成分与说明书禁忌，避免重复叠加用药")

        if profile and profile.get("chronicDiseases"):
            chronic = "、".join(str(c) for c in profile["chronicDiseases"])
            focus_points.append(f"您档案中记录有慢病史（{chronic}），日常波动建议持续记录并在复诊时反馈")
        else:
            focus_points.append("观察症状是否持续超过 3 天或反复加重，必要时及时线下就医")

    # 3、封装统一参考卡片与固定安全免责声明
    summary_card = ConsultSummaryCard(
        title=card_title,
        focus_points=focus_points[:4],
        references=references,
        next_step_actions=DEFAULT_NEXT_STEP_ACTIONS,
        urgent_notice=DEFAULT_URGENT_NOTICE,
    )
    return {
        "answer_text": "\n".join(parts),
        "summary_card": summary_card.model_dump(),
        "disclaimer": STANDARD_DISCLAIMER,
        "provider": provider_tag,
        "degraded": degraded,
    }


def make_generator_node(
    llm_client: LlmClientService | None = None,
    settings: Settings | None = None,
) -> Callable[[ConsultGraphState], Awaitable[dict[str, Any]]]:
    """
    构造绑定大模型客户端与系统配置的结构化健康参考生成节点

    @param llm_client 对话大模型客户端实例
    @param settings 全局运行时配置实例
    @return 异步状态图生成节点函数
    @author xiaoqi
    @date 2026-12-04
    """

    async def _node(state: ConsultGraphState) -> dict[str, Any]:
        """
        执行最终结构化健康参考生成，依次覆盖急诊短路、在线大模型与离线降级路径

        @param state 当前问诊图状态字典
        @return 包含完整响应字段的状态增量字典
        @author xiaoqi
        @date 2026-12-04
        """
        # 1、组装经核验的真实引用溯源列表与提供方标识
        references = _collect_verified_references(state)
        provider_name = (
            settings.ai_provider.strip().lower()
            if settings and settings.ai_provider.strip()
            else "mock"
        )
        base_degraded = bool(state.get("error_degraded"))

        # 2、若触发急危重症护栏则直接输出急诊提示，不调用大模型
        if state.get("is_urgent"):
            return _build_urgent_response(
                state,
                references,
                provider_name if (llm_client and llm_client.is_ready) else "mock",
            )

        # 3、未启用在线大模型时使用合规模板分支输出
        if llm_client is None or not llm_client.is_ready:
            return _build_template_response(state, references, "mock", base_degraded)

        # 4、在线大模型分支：按会话模式加载对应模板并执行强类型结构化生成
        is_record_mode = (
            state.get("session_type") == "RECORD_ANALYSIS"
            or state.get("endpoint_mode") == "analyze_record"
        )
        chunks = list(state.get("retrieved_chunks") or [])
        evidence_sufficient = bool(state.get("evidence_sufficient"))
        question = str(state.get("question") or "").strip()

        try:
            if is_record_mode:
                prompt_template = load_prompt("record_analysis.txt")
                system_prompt = prompt_template.format(
                    library_docs=_format_library_docs(list(state.get("library_docs") or [])),
                    uploaded_files=_format_uploaded_files(list(state.get("uploaded_files") or [])),
                    retrieved_context=_format_retrieved_context(chunks),
                    question=question,
                )
            else:
                prompt_template = load_prompt("consult_system.txt")
                retrieved_ctx = (
                    _format_retrieved_context(chunks)
                    if evidence_sufficient
                    else "（当前知识库中暂无充分直接匹配依据，请明确提示用户“暂无充分依据，请咨询专业医师”，勿编造医学结论）"
                )
                system_prompt = prompt_template.format(
                    profile_summary=format_profile_summary(state.get("profile_summary")),
                    retrieved_context=retrieved_ctx,
                    question=question,
                )

            user_prompt = f"用户咨询问题：{question}\n请输出结构化健康参考分析。"
            llm_result = await llm_client.generate_structured(
                system_prompt=system_prompt,
                user_prompt=user_prompt,
                output_schema=LlmConsultOutput,
            )

            focus_points = [item.strip() for item in llm_result.focus_points if item and item.strip()][:4]
            if not focus_points:
                focus_points = ["注意观察症状变化并保留近期健康记录，必要时前往正规医院面诊"]

            summary_card = ConsultSummaryCard(
                title="病历资料参考梳理" if is_record_mode else "健康参考分析",
                focus_points=focus_points,
                references=references,
                next_step_actions=DEFAULT_NEXT_STEP_ACTIONS,
                urgent_notice=llm_result.urgent_notice.strip() or DEFAULT_URGENT_NOTICE,
            )
            return {
                "answer_text": llm_result.answer_text.strip(),
                "summary_card": summary_card.model_dump(),
                "disclaimer": STANDARD_DISCLAIMER,
                "provider": provider_name,
                "degraded": base_degraded,
            }
        except Exception as exc:
            # 5、在线生成超时或异常时平滑切换至安全降级模板，避免接口报错
            logger.warning("LLM 结构化生成异常，切换安全降级兜底响应: %s", exc)
            return _build_template_response(state, references, "fallback", True)

    return _node


async def generator_node(state: ConsultGraphState) -> dict[str, Any]:
    """
    默认无参生成节点，供独立单元测试或静态编译骨架调用

    @param state 当前问诊图状态字典
    @return 包含最终响应字段的状态增量字典
    @author xiaoqi
    @date 2026-12-04
    """
    return await make_generator_node()(state)
