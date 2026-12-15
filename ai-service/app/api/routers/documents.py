"""
病历与检验资料多模态解析内部路由

@author xiaoqi
@date 2026-12-15
"""

from typing import Annotated

from fastapi import APIRouter, Depends

from app.api.deps import get_medical_doc_parser, require_internal_token
from app.core.logging import get_logger
from app.schemas.document import DocumentParseRequest, DocumentParseResponse
from app.services.medical_doc_parser import MedicalDocumentParser

# 内部文档解析路由日志记录器
logger = get_logger(__name__)

# 内部文档解析路由分组（强制校验内部共享令牌）
router = APIRouter(
    prefix="/internal/ai/documents",
    tags=["AI 医疗文档解析内部接口"],
    dependencies=[Depends(require_internal_token)],
)


@router.post("/parse", response_model=DocumentParseResponse, response_model_by_alias=True)
async def parse_medical_documents(
    payload: DocumentParseRequest,
    parser: Annotated[MedicalDocumentParser, Depends(get_medical_doc_parser)],
) -> DocumentParseResponse:
    """
    对健康资料库附件或问诊上传附件执行多模态 VLM-OCR、扫描件分页抽取、参考区间复核与 PII 脱敏

    @param payload 待解析文档与附件列表请求
    @param parser 医疗文档解析服务实例
    @return 结构化文档解析与脱敏汇总结果
    @author xiaoqi
    @date 2026-12-15
    """
    logger.info(
        "收到内部医疗文档解析请求: userId=%s docId=%s files=%d",
        payload.user_id,
        payload.doc_id,
        len(payload.files),
    )
    return await parser.parse_documents(payload)
