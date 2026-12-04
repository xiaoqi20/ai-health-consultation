"""RAG 医学知识库切片入库与索引删除契约模型。"""

from typing import Literal

from pydantic import Field

from app.schemas.common import CamelModel

SupportedKnowledgeExt = Literal["pdf", "txt", "md"]
KnowledgeIndexStatus = Literal["INDEXED", "FAILED"]


class RagDocIndexRequest(CamelModel):
    """医学知识库文档解析切片并写入向量库入参。"""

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


class RagDocIndexResponse(CamelModel):
    """医学知识库文档向量入库结果出参。"""

    doc_id: int = Field(..., gt=0, description="知识库文档唯一标识")
    chunk_count: int = Field(default=0, ge=0, description="成功写入的文本切片数量")
    index_status: KnowledgeIndexStatus = Field(..., description="本次入库结果状态")
    message: str = Field(default="", description="处理结果摘要或失败原因说明")


class RagDocDeleteResponse(CamelModel):
    """按文档标识清理向量索引出参。"""

    doc_id: int = Field(..., gt=0, description="已清理索引的知识库文档标识")
    deleted_count: int = Field(default=0, ge=0, description="清理的向量切片数量")
    status: str = Field(default="DELETED", description="删除操作结果状态")
