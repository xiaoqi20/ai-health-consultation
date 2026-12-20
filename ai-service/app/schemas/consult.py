"""
AI 问诊与病历参考分析内部网关契约模型（严格对齐 Java 网关请求与响应）

@author xiaoqi
@date 2026-12-04
"""

from typing import Literal

from pydantic import Field

from app.schemas.common import CamelModel

# 支持的 AI 会话模式枚举类型
ConsultSessionType = Literal["GENERAL_QA", "SYMPTOM_ANALYSIS", "RECORD_ANALYSIS"]

# 支持的 AI 单次回复展示类型枚举
ConsultReplyType = Literal["TEXT", "CLARIFICATION", "ANALYSIS", "URGENT"]

# 支持的引用溯源来源类型枚举
ReferenceSourceType = Literal["PROFILE", "LIBRARY_DOC", "UPLOAD_FILE", "KNOWLEDGE"]


class HistoryItem(CamelModel):
    """
    最近多轮对话历史摘要条目

    @param role 消息角色（user / assistant）
    @param content 历史消息文本内容
    @author xiaoqi
    @date 2026-12-04
    """

    role: str = Field(..., min_length=1, description="消息角色（user / assistant）")
    content: str = Field(..., description="历史消息文本内容")


class ProfileSummary(CamelModel):
    """
    已授权的脱敏健康档案摘要（不含姓名与手机号等直接身份标识）

    @param gender 性别
    @param blood_type 血型
    @param height_cm 身高（厘米）
    @param weight_kg 体重（千克）
    @param allergies 已知过敏史列表
    @param chronic_diseases 慢性病史列表
    @param family_histories 家族病史列表
    @author xiaoqi
    @date 2026-12-04
    """

    gender: str | None = Field(default=None, description="性别")
    blood_type: str | None = Field(default=None, description="血型")
    height_cm: str | None = Field(default=None, description="身高（厘米）")
    weight_kg: str | None = Field(default=None, description="体重（千克）")
    allergies: list[str] = Field(default_factory=list, description="已知过敏史列表")
    chronic_diseases: list[str] = Field(default_factory=list, description="慢性病史列表")
    family_histories: list[str] = Field(default_factory=list, description="家族病史列表")


class FileContext(CamelModel):
    """
    本次上传或资料库关联的病历附件元信息与受控本地路径

    @param file_id 附件记录标识
    @param file_name 原始文件名
    @param file_type 文件类型或扩展名
    @param file_path 本机受控目录下的绝对路径（可选）
    @param mime_type 真实媒体类型（可选）
    @author xiaoqi
    @date 2026-12-04
    """

    file_id: int = Field(..., description="附件记录 ID")
    file_name: str = Field(..., min_length=1, description="原始文件名")
    file_type: str | None = Field(default=None, description="文件类型或扩展名")
    file_path: str | None = Field(default=None, description="本机受控目录下的绝对路径")
    mime_type: str | None = Field(default=None, description="真实媒体类型")


class DocContext(CamelModel):
    """
    用户显式关联的个人健康资料元信息、已提取摘要及附件列表

    @param doc_id 资料记录标识
    @param title 资料标题
    @param doc_type_label 资料分类标签
    @param visit_date 就诊或检查日期
    @param remark 用户补充说明
    @param ocr_text 已解析落库的辅助文本摘要（可选）
    @param files 关联附件清单（当尚未完成后台解析时供实时抽取，可选）
    @author xiaoqi
    @date 2026-12-04
    """

    doc_id: int = Field(..., description="资料记录 ID")
    title: str = Field(..., min_length=1, description="资料标题")
    doc_type_label: str | None = Field(default=None, description="资料分类标签")
    visit_date: str | None = Field(default=None, description="就诊或检查日期")
    remark: str | None = Field(default=None, description="用户补充说明")
    ocr_text: str | None = Field(default=None, description="已解析的辅助文本摘要")
    files: list[FileContext] = Field(default_factory=list, description="关联附件清单")


class ConsultGatewayRequest(CamelModel):
    """
    AI 问诊与病历参考分析内部调用入参

    @param user_id 内部审计关联用户标识
    @param session_type 会话模式（GENERAL_QA / SYMPTOM_ANALYSIS / RECORD_ANALYSIS）
    @param question 本次健康咨询正文
    @param history 最近多轮对话摘要列表
    @param profile_summary 已授权健康档案摘要，未授权时为空
    @param library_docs 显式关联的健康资料列表
    @param uploaded_files 本次随问上传的附件元信息列表
    @author xiaoqi
    @date 2026-12-04
    """

    user_id: int = Field(..., gt=0, description="内部审计关联用户 ID")
    session_type: ConsultSessionType = Field(
        default="GENERAL_QA",
        description="会话模式：GENERAL_QA / SYMPTOM_ANALYSIS / RECORD_ANALYSIS",
    )
    question: str = Field(..., min_length=1, max_length=4000, description="本次健康咨询正文")
    history: list[HistoryItem] = Field(default_factory=list, description="最近多轮对话摘要")
    profile_summary: ProfileSummary | None = Field(
        default=None,
        description="已授权健康档案摘要，未授权时为空",
    )
    library_docs: list[DocContext] = Field(
        default_factory=list,
        description="显式关联的健康资料列表",
    )
    uploaded_files: list[FileContext] = Field(
        default_factory=list,
        description="本次随问上传的附件元信息列表",
    )


class ConsultReference(CamelModel):
    """
    AI 答复引用溯源项，用于展示参考依据

    @param source_type 引用来源类型（PROFILE / LIBRARY_DOC / UPLOAD_FILE / KNOWLEDGE）
    @param source_id 来源记录主键标识（个人档案可为空）
    @param title 来源展示标题
    @author xiaoqi
    @date 2026-12-04
    """

    source_type: ReferenceSourceType = Field(..., description="引用来源类型")
    source_id: int | None = Field(default=None, description="来源记录主键 ID")
    title: str = Field(..., min_length=1, description="来源展示标题")


class ConsultSummaryCard(CamelModel):
    """
    结构化健康参考卡片（不包含临床诊断结论、疾病概率或处方）

    @param title 卡片标题
    @param focus_points 建议重点关注方向列表
    @param references 引用参考来源列表
    @param next_step_actions 进一步就医引导动作编码列表
    @param visit_advice 常规按需就医建议（非紧急红色警示）
    @param urgent_notice 历史兼容急诊警示文案字段（常规卡片默认留空）
    @author xiaoqi
    @date 2026-12-04
    """

    title: str = Field(..., description="卡片标题")
    focus_points: list[str] = Field(default_factory=list, description="建议重点关注方向")
    references: list[ConsultReference] = Field(default_factory=list, description="引用参考来源列表")
    next_step_actions: list[str] = Field(
        default_factory=list,
        description="进一步就医引导动作编码（如 EXP_CONSULT / NEARBY_HOSPITAL）",
    )
    visit_advice: str = Field(default="", description="常规按需就医建议（非紧急警示）")
    urgent_notice: str = Field(default="", description="历史兼容急诊警示文案字段")


class ConsultGatewayResponse(CamelModel):
    """
    AI 问诊与病历参考分析内部调用出参（同时作为内部流式问诊 result 终态事件载荷，不含数据库消息 ID）

    @param reply_type 单次回复类型（TEXT / CLARIFICATION / ANALYSIS / URGENT）
    @param answer_text 健康参考正文
    @param summary_card 结构化健康参考卡片（仅 ANALYSIS 类型返回，否则为 None）
    @param urgent_notice 独立紧急风险提示文案（仅 URGENT 场景返回）
    @param disclaimer 固定医疗安全免责声明
    @param quick_replies 供患者一键点击直接回复的快捷选项列表（最多 3 条）
    @param provider 实际执行路径标识（mock / openai / rag / fallback）
    @param degraded 是否触发安全降级兜底
    @author xiaoqi
    @date 2026-12-04
    """

    reply_type: ConsultReplyType = Field(default="TEXT", description="单次回复展示类型")
    answer_text: str = Field(..., description="健康参考正文")
    summary_card: ConsultSummaryCard | None = Field(
        default=None,
        description="结构化健康参考卡片，仅 ANALYSIS 类型填充",
    )
    urgent_notice: str = Field(default="", description="独立紧急风险提示文案，仅 URGENT 场景填充")
    disclaimer: str = Field(..., description="固定医疗安全免责声明")
    quick_replies: list[str] = Field(
        default_factory=list,
        description="供患者一键点击直接回复的快捷选项列表（最多 3 条）",
    )
    provider: str = Field(..., description="实际执行路径标识（mock / openai / rag）")
    degraded: bool = Field(default=False, description="是否触发安全降级兜底")
