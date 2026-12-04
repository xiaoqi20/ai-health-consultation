"""AI 问诊与病历参考分析内部网关契约模型（严格对齐 Java AiConsultGatewayRequest/Response）。"""

from typing import Literal

from pydantic import Field

from app.schemas.common import CamelModel

ConsultSessionType = Literal["GENERAL_QA", "SYMPTOM_ANALYSIS", "RECORD_ANALYSIS"]
ReferenceSourceType = Literal["PROFILE", "LIBRARY_DOC", "UPLOAD_FILE", "KNOWLEDGE"]


class HistoryItem(CamelModel):
    """最近多轮对话历史摘要条目。"""

    role: str = Field(..., min_length=1, description="消息角色（user / assistant）")
    content: str = Field(..., description="历史消息文本内容")


class ProfileSummary(CamelModel):
    """已授权的脱敏健康档案摘要（不含姓名与手机号等直接身份标识）。"""

    gender: str | None = Field(default=None, description="性别")
    blood_type: str | None = Field(default=None, description="血型")
    height_cm: str | None = Field(default=None, description="身高（厘米）")
    weight_kg: str | None = Field(default=None, description="体重（千克）")
    allergies: list[str] = Field(default_factory=list, description="已知过敏史列表")
    chronic_diseases: list[str] = Field(default_factory=list, description="慢性病史列表")
    family_histories: list[str] = Field(default_factory=list, description="家族病史列表")


class DocContext(CamelModel):
    """用户显式关联的个人健康资料元信息。"""

    doc_id: int = Field(..., description="资料记录 ID")
    title: str = Field(..., min_length=1, description="资料标题")
    doc_type_label: str | None = Field(default=None, description="资料分类标签")
    visit_date: str | None = Field(default=None, description="就诊或检查日期")
    remark: str | None = Field(default=None, description="用户补充说明")


class FileContext(CamelModel):
    """本次上传的临时病历附件元信息。"""

    file_id: int = Field(..., description="附件记录 ID")
    file_name: str = Field(..., min_length=1, description="原始文件名")
    file_type: str | None = Field(default=None, description="文件类型或扩展名")


class ConsultGatewayRequest(CamelModel):
    """AI 问诊与病历参考分析内部调用入参。"""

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
    """AI 答复引用溯源项，用于展示参考依据。"""

    source_type: ReferenceSourceType = Field(..., description="引用来源类型")
    source_id: int | None = Field(default=None, description="来源记录主键 ID")
    title: str = Field(..., min_length=1, description="来源展示标题")


class ConsultSummaryCard(CamelModel):
    """结构化健康参考卡片（不包含临床诊断结论、疾病概率或处方）。"""

    title: str = Field(..., description="卡片标题")
    focus_points: list[str] = Field(default_factory=list, description="建议重点关注方向")
    references: list[ConsultReference] = Field(default_factory=list, description="引用参考来源列表")
    next_step_actions: list[str] = Field(
        default_factory=list,
        description="进一步就医引导动作编码（如 EXP_CONSULT / NEARBY_HOSPITAL）",
    )
    urgent_notice: str = Field(default="", description="急危重症线下就医提示文案")


class ConsultGatewayResponse(CamelModel):
    """AI 问诊与病历参考分析内部调用出参。"""

    answer_text: str = Field(..., description="健康参考正文")
    summary_card: ConsultSummaryCard = Field(..., description="结构化健康参考卡片")
    disclaimer: str = Field(..., description="固定医疗安全免责声明")
    provider: str = Field(..., description="实际执行路径标识（mock / openai / rag）")
    degraded: bool = Field(default=False, description="是否触发安全降级兜底")
