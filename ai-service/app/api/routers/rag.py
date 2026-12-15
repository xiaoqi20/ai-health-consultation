"""
RAG 医学知识库切片入库与向量索引管理内部路由

@author xiaoqi
@date 2026-12-04
"""

from typing import Annotated

from fastapi import APIRouter, Depends, Path

from app.api.deps import (
    get_document_parser,
    get_embedding_service,
    get_milvus_store,
    get_settings_dep,
    get_vlm_client,
    require_internal_token,
)
from app.core.config import Settings
from app.core.logging import get_logger
from app.schemas.rag import RagDocDeleteResponse, RagDocIndexRequest, RagDocIndexResponse
from app.services.document_parser import DocumentParser
from app.services.embeddings import EmbeddingService
from app.services.milvus_store import MilvusStore
from app.services.vlm_client import VlmClientService

# RAG 路由模块日志记录器
logger = get_logger(__name__)

# 内部知识库管理路由分组（强制校验内部共享令牌）
router = APIRouter(
    prefix="/internal/rag",
    tags=["RAG 医学知识库内部接口"],
    dependencies=[Depends(require_internal_token)],
)


@router.post("/docs", response_model=RagDocIndexResponse, response_model_by_alias=True)
async def index_knowledge_doc(
    payload: RagDocIndexRequest,
    parser: Annotated[DocumentParser, Depends(get_document_parser)],
    embeddings: Annotated[EmbeddingService, Depends(get_embedding_service)],
    milvus_store: Annotated[MilvusStore, Depends(get_milvus_store)],
    vlm_client: Annotated[VlmClientService, Depends(get_vlm_client)],
    settings: Annotated[Settings, Depends(get_settings_dep)],
) -> RagDocIndexResponse:
    """
    解析知识库文档切片、生成向量并幂等写入检索索引

    @param payload 知识库文档解析与入库请求参数
    @param parser 医学文档解析切片服务
    @param embeddings 文本向量化服务
    @param milvus_store 向量存储与混合检索服务
    @param vlm_client 多模态视觉大模型客户端（用于扫描 PDF 兜底提取）
    @param settings 全局运行时配置
    @return 文档向量入库结果视图
    @author xiaoqi
    @date 2026-12-04
    """
    logger.info(
        "开始处理内部 RAG 文档入库: docId=%s category=%s ext=%s",
        payload.doc_id,
        payload.category,
        payload.file_ext,
    )
    try:
        # 1、异步执行文档读取与医学切片（支持文本 PDF 与扫描件 VLM 兜底）
        chunks = await parser.parse_and_split_async(
            payload,
            vlm_client=vlm_client,
            max_vlm_pages=settings.vlm_max_pages_per_knowledge_doc,
        )

        # 2、批量生成切片文本的稠密向量表示
        vectors = await embeddings.embed_documents([chunk.content for chunk in chunks])

        # 3、先清理同文档历史索引再写入，确保重复入库或版本更新时不会产生脏切片
        await milvus_store.delete_by_doc_id(payload.doc_id)
        written_count = await milvus_store.upsert_chunks(chunks, vectors)
        return RagDocIndexResponse(
            doc_id=payload.doc_id,
            chunk_count=written_count,
            index_status="INDEXED",
            message=f"成功切片并入库 {written_count} 个医学知识片段（引擎：{milvus_store.backend_mode}）",
        )
    except Exception as exc:
        logger.warning("RAG 文档入库失败: docId=%s error=%s", payload.doc_id, exc)
        return RagDocIndexResponse(
            doc_id=payload.doc_id,
            chunk_count=0,
            index_status="FAILED",
            message=str(exc) or "知识库文档解析或入库失败",
        )


@router.delete("/docs/{doc_id}", response_model=RagDocDeleteResponse, response_model_by_alias=True)
async def delete_knowledge_doc_index(
    doc_id: Annotated[int, Path(gt=0, description="待清理索引的知识文档标识")],
    milvus_store: Annotated[MilvusStore, Depends(get_milvus_store)],
) -> RagDocDeleteResponse:
    """
    按文档标识精准清理向量索引切片

    @param doc_id 待清理索引的知识文档唯一标识
    @param milvus_store 向量存储与混合检索服务
    @return 索引删除结果视图
    @author xiaoqi
    @date 2026-12-04
    """
    deleted_count = await milvus_store.delete_by_doc_id(doc_id)
    logger.info("完成内部 RAG 文档索引清理: docId=%s deleted=%d", doc_id, deleted_count)
    return RagDocDeleteResponse(
        doc_id=doc_id,
        deleted_count=deleted_count,
        status="DELETED",
    )
