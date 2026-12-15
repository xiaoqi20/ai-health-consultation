"""
多模态病历与检验资料解析内部网关契约模型

@author xiaoqi
@date 2026-12-15
"""

from typing import Literal

from pydantic import Field

from app.schemas.common import CamelModel

# 支持的文档解析整体状态
DocumentParseStatus = Literal["SUCCESS", "BLOCKED", "FAILED"]

# 支持的医疗文档内容分类枚举
DocumentContentCategory = Literal[
    "LAB_REPORT",
    "EXAM_TEXT_REPORT",
    "MEDICAL_RECORD",
    "PRESCRIPTION",
    "RAW_MEDICAL_IMAGE",
    "NON_MEDICAL",
    "UNKNOWN",
]

# 支持的图像/扫描件清晰度分级
DocumentQualityLevel = Literal[
    "GOOD",
    "BLURRY",
    "PARTIAL_OCCLUDED",
    "HANDWRITTEN",
    "UNKNOWN",
]

# 支持的检验指标异常状态枚举
LabItemFlag = Literal["HIGH", "LOW", "NORMAL", "UNKNOWN"]


class DocumentFileInput(CamelModel):
    """
    待解析的本地医疗附件文件描述

    @param file_id 附件主键标识（可选）
    @param file_name 原始文件名
    @param file_path 本机受控目录下的绝对路径
    @param mime_type 真实媒体类型
    @param file_ext 文件扩展名（pdf / jpg / png）
    @author xiaoqi
    @date 2026-12-15
    """

    file_id: int | None = Field(default=None, description="附件主键 ID")
    file_name: str = Field(..., min_length=1, description="原始文件名")
    file_path: str = Field(..., min_length=1, description="本机受控目录下的绝对路径")
    mime_type: str | None = Field(default=None, description="真实媒体类型")
    file_ext: str | None = Field(default=None, description="文件扩展名")


class DocumentParseRequest(CamelModel):
    """
    文档多模态解析内部网关请求模型

    @param user_id 内部审计关联用户标识
    @param doc_id 健康资料主键标识（可选）
    @param title 资料标题（可选）
    @param doc_type_label 资料分类中文名称（可选）
    @param visit_date 就诊或检查日期（可选）
    @param files 待解析附件列表
    @param max_vlm_pages 本次请求允许调用视觉解析的最大页数预算
    @author xiaoqi
    @date 2026-12-15
    """

    user_id: int = Field(..., gt=0, description="内部审计关联用户 ID")
    doc_id: int | None = Field(default=None, description="健康资料 ID")
    title: str | None = Field(default=None, description="资料标题")
    doc_type_label: str | None = Field(default=None, description="资料分类标签")
    visit_date: str | None = Field(default=None, description="就诊或检查日期")
    files: list[DocumentFileInput] = Field(..., min_length=1, description="待解析附件列表")
    max_vlm_pages: int | None = Field(
        default=None,
        ge=1,
        le=50,
        description="本次请求允许调用视觉解析的最大页数预算",
    )


class LabItem(CamelModel):
    """
    结构化检验指标条目及参考区间复核结果

    @param name 检验项目名称
    @param value 检验结果值
    @param unit 结果单位
    @param ref_range 参考区间文本
    @param flag 异常判定标记（HIGH / LOW / NORMAL / UNKNOWN）
    @param page 来源页码（从 1 开始）
    @param uncertain 是否因模糊/遮挡/手写导致不确定
    @param needs_review 是否需要人工核对原件（如数值与参考区间复核冲突）
    @param review_note 复核提示说明
    @author xiaoqi
    @date 2026-12-15
    """

    name: str = Field(..., min_length=1, description="检验项目名称")
    value: str = Field(..., min_length=1, description="检验结果值")
    unit: str = Field(default="", description="结果单位")
    ref_range: str = Field(default="", description="参考区间文本")
    flag: LabItemFlag = Field(default="UNKNOWN", description="异常判定标记")
    page: int = Field(default=1, ge=1, description="来源页码")
    uncertain: bool = Field(default=False, description="是否模糊或手写待核对")
    needs_review: bool = Field(default=False, description="是否与参考区间复核不一致")
    review_note: str = Field(default="", description="复核提示说明")


class DocumentParseResponse(CamelModel):
    """
    文档多模态解析内部网关响应模型

    @param status 解析整体状态（SUCCESS / BLOCKED / FAILED）
    @param content_category 识别出的文档内容类型
    @param quality_level 图像或扫描件清晰度分级
    @param exam_date 提取出的报告检查日期
    @param total_pages 待解析文件总页数
    @param parsed_pages 实际完成解析的页数
    @param page_coverage 页码解析覆盖率说明
    @param lab_items 结构化检验指标列表
    @param summary_text 脱敏后的客观摘要说明
    @param formatted_text 可直接持久化或喂给问诊模型的脱敏可读汇总文本
    @param guardrail_blocked 是否触发原始医学影像安全护栏拦截
    @param guardrail_reason 安全护栏拦截原因说明
    @param warnings 解析警告或降级提示列表
    @param provider 实际执行模式（mock / openai / hybrid）
    @param degraded 是否发生多模态能力降级
    @author xiaoqi
    @date 2026-12-15
    """

    status: DocumentParseStatus = Field(..., description="解析整体状态")
    content_category: DocumentContentCategory = Field(
        default="UNKNOWN",
        description="识别出的文档内容类型",
    )
    quality_level: DocumentQualityLevel = Field(
        default="UNKNOWN",
        description="图像或扫描件清晰度分级",
    )
    exam_date: str = Field(default="", description="提取出的报告检查日期")
    total_pages: int = Field(default=0, ge=0, description="总页数")
    parsed_pages: int = Field(default=0, ge=0, description="已解析页数")
    page_coverage: str = Field(default="", description="页码覆盖率说明")
    lab_items: list[LabItem] = Field(default_factory=list, description="结构化检验指标列表")
    summary_text: str = Field(default="", description="客观摘要说明")
    formatted_text: str = Field(default="", description="脱敏后的可读结构化摘要文本")
    guardrail_blocked: bool = Field(default=False, description="是否触发原始影像安全护栏")
    guardrail_reason: str = Field(default="", description="安全护栏拦截说明")
    warnings: list[str] = Field(default_factory=list, description="解析提醒与降级警告")
    provider: str = Field(default="mock", description="实际执行提供方")
    degraded: bool = Field(default=False, description="是否发生视觉解析降级")
