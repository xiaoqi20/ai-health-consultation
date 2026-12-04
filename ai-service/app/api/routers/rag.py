"""RAG 医学知识库切片入库与向量索引管理内部路由骨架（Phase 4.2 实现业务）。"""

from typing import Annotated

from fastapi import APIRouter, Depends, Path

from app.api.deps import (
    get_document_parser,
    get_embedding_service,
    get_milvus_store,
    require_internal_token,
)
from app.core.logging import get_logger
from app.schemas.rag import RagDocDeleteResponse, RagDocIndexRequest, RagDocIndexResponse
from app.services.document_parser import DocumentParser
from app.services.embeddings import EmbeddingService
from app.services.milvus_store import MilvusStore

logger = get_logger(__name__)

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
) -> RagDocIndexResponse:
    """解析知识库文档切片并写入 Milvus 向量索引骨架接口。"""
    _ = (parser, embeddings, milvus_store)
    logger.info(
        "收到内部 RAG 文档入库骨架请求: docId=%s category=%s ext=%s",
        payload.doc_id,
        payload.category,
        payload.file_ext,
    )
    raise NotImplementedError("TODO(Phase 4.2): 知识库文档切片与 Milvus 入库业务逻辑尚未实现")


@router.delete("/docs/{doc_id}", response_model=RagDocDeleteResponse, response_model_by_alias=True)
async def delete_knowledge_doc_index(
    doc_id: Annotated[int, Path(gt=0, description="待清理索引的知识文档标识")],
    milvus_store: Annotated[MilvusStore, Depends(get_milvus_store)],
) -> RagDocDeleteResponse:
    """按文档标识清理 Milvus 对应向量切片骨架接口。"""
    _ = milvus_store
    logger.info("收到内部 RAG 文档删除索引骨架请求: docId=%s", doc_id)
    raise NotImplementedError("TODO(Phase 4.2): 按文档标识清理 Milvus 向量索引业务逻辑尚未实现")
