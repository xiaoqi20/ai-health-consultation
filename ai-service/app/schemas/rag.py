"""
RAG 医学知识库切片入库与索引删除契约模型

@author xiaoqi
@date 2026-12-04
"""

from typing import Literal, Self

from pydantic import Field, model_validator

from app.schemas.common import CamelModel

# 支持导入知识库的原始文件格式枚举
SupportedKnowledgeExt = Literal["pdf", "txt", "md"]

# 知识库文档向量索引结果状态枚举
KnowledgeIndexStatus = Literal["INDEXED", "FAILED"]


class RagDocIndexRequest(CamelModel):
    """
    医学知识库文档解析切片并写入向量库入参

    @param doc_id 知识库文档唯一标识
    @param title 文档标题
    @param category 医学分类标签
    @param source 权威出处或指南名称
    @param version 文档内容版本号
    @param file_ext 原始文档格式（pdf / txt / md）
    @param file_path Java 后端受保护目录中的本地文件路径（与 raw_text 二选一）
    @param raw_text 纯文本正文内容（用于文本直传解析与测试）
    @param updated_at 文档最新更新时间字符串
    @author xiaoqi
    @date 2026-12-04
    """

    doc_id: int = Field(..., gt=0, description="知识库文档唯一标识")
    title: str = Field(..., min_length=1, max_length=200, description="文档标题")
    category: str = Field(..., min_length=1, max_length=64, description="医学分类标签")
    source: str = Field(default="", max_length=128, description="权威出处或指南名称")
    version: str = Field(default="v1.0", max_length=32, description="文档内容版本号")
    file_ext: SupportedKnowledgeExt = Field(..., description="原始文档格式（pdf / txt / md）")
    file_path: str | None = Field(
        default=None,
        description="Java 后端受保护目录中的本地文件路径（与 rawText 二选一）",
    )
    raw_text: str | None = Field(
        default=None,
        description="纯文本正文内容（用于文本直传解析与测试）",
    )
    updated_at: str | None = Field(default=None, description="文档最新更新时间字符串")

    @model_validator(mode="after")
    def validate_content_source(self) -> Self:
        """
        校验文件路径与纯文本正文至少提供其一，防止空文档进入解析流程

        @return 校验通过后的请求模型实例
        @author xiaoqi
        @date 2026-12-04
        """
        has_path = bool(self.file_path and self.file_path.strip())
        has_text = bool(self.raw_text and self.raw_text.strip())
        if not has_path and not has_text:
            raise ValueError("必须提供 filePath 或 rawText 之一")
        return self


class RagDocIndexResponse(CamelModel):
    """
    医学知识库文档向量入库结果出参

    @param doc_id 知识库文档唯一标识
    @param chunk_count 成功写入的文本切片数量
    @param index_status 本次入库结果状态（INDEXED / FAILED）
    @param message 处理结果摘要或失败原因说明
    @author xiaoqi
    @date 2026-12-04
    """

    doc_id: int = Field(..., gt=0, description="知识库文档唯一标识")
    chunk_count: int = Field(default=0, ge=0, description="成功写入的文本切片数量")
    index_status: KnowledgeIndexStatus = Field(..., description="本次入库结果状态")
    message: str = Field(default="", description="处理结果摘要或失败原因说明")


class RagDocDeleteResponse(CamelModel):
    """
    按文档标识清理向量索引出参

    @param doc_id 已清理索引的知识库文档标识
    @param deleted_count 清理的向量切片数量
    @param status 删除操作结果状态
    @author xiaoqi
    @date 2026-12-04
    """

    doc_id: int = Field(..., gt=0, description="已清理索引的知识库文档标识")
    deleted_count: int = Field(default=0, ge=0, description="清理的向量切片数量")
    status: str = Field(default="DELETED", description="删除操作结果状态")
