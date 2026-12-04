"""FastAPI 依赖注入容器与内部服务提取器。"""

from dataclasses import dataclass
from typing import Annotated

from fastapi import Depends, Request
from langgraph.graph.state import CompiledStateGraph

from app.core.config import Settings, get_settings
from app.core.security import verify_internal_token
from app.graph.workflow import build_consult_graph
from app.services.document_parser import DocumentParser
from app.services.embeddings import EmbeddingService
from app.services.llm_client import LlmClientService
from app.services.milvus_store import MilvusStore


@dataclass(slots=True)
class AppContainer:
    """应用级单例服务与状态图容器，由 lifespan 统一管理生命周期。"""

    settings: Settings
    milvus_store: MilvusStore
    embedding_service: EmbeddingService
    llm_client: LlmClientService
    document_parser: DocumentParser
    consult_graph: CompiledStateGraph


def create_container(settings: Settings) -> AppContainer:
    """组装应用依赖容器实例。"""
    return AppContainer(
        settings=settings,
        milvus_store=MilvusStore(settings),
        embedding_service=EmbeddingService(settings),
        llm_client=LlmClientService(settings),
        document_parser=DocumentParser(),
        consult_graph=build_consult_graph(),
    )


def get_container(request: Request) -> AppContainer:
    """从 FastAPI app.state 读取容器（未触发 lifespan 时按当前配置惰性创建）。"""
    container = getattr(request.app.state, "container", None)
    if container is None:
        container = create_container(get_settings())
        request.app.state.container = container
    return container


def get_milvus_store(
    container: Annotated[AppContainer, Depends(get_container)],
) -> MilvusStore:
    """注入 Milvus 知识库存储骨架。"""
    return container.milvus_store


def get_embedding_service(
    container: Annotated[AppContainer, Depends(get_container)],
) -> EmbeddingService:
    """注入 Embedding 服务骨架。"""
    return container.embedding_service


def get_llm_client(
    container: Annotated[AppContainer, Depends(get_container)],
) -> LlmClientService:
    """注入对话大模型客户端骨架。"""
    return container.llm_client


def get_document_parser(
    container: Annotated[AppContainer, Depends(get_container)],
) -> DocumentParser:
    """注入医学文档解析与切片器骨架。"""
    return container.document_parser


def get_consult_graph(
    container: Annotated[AppContainer, Depends(get_container)],
) -> CompiledStateGraph:
    """注入已编译的 LangGraph 问诊状态图骨架。"""
    return container.consult_graph


require_internal_token = verify_internal_token
