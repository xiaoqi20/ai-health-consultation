"""
FastAPI 依赖注入容器与内部服务提取器

@author xiaoqi
@date 2026-12-04
"""

from dataclasses import dataclass
from typing import Annotated

from fastapi import Depends, Request
from langgraph.graph.state import CompiledStateGraph

from app.core.config import Settings, get_settings
from app.core.security import verify_internal_token
from app.graph.workflow import build_consult_graph
from app.services.backend_context_client import BackendContextClient
from app.services.document_parser import DocumentParser
from app.services.embeddings import EmbeddingService
from app.services.llm_client import LlmClientService
from app.services.medical_doc_parser import MedicalDocumentParser
from app.services.milvus_store import MilvusStore
from app.services.reranker import RerankerService
from app.services.vlm_client import VlmClientService
from app.services.voice_asr import VoiceAsrService
from app.services.voice_hotwords import VoiceHotwordService


@dataclass(slots=True)
class AppContainer:
    """
    应用级单例服务与状态图容器，由 lifespan 统一管理生命周期

    @param settings 全局运行时配置实例
    @param milvus_store Milvus 向量库混合检索存储服务
    @param embedding_service 文本向量化服务
    @param reranker_service 轻量语义重排服务
    @param llm_client 对话大模型客户端服务
    @param vlm_client 多模态视觉大模型客户端服务
    @param document_parser 医学文档解析与切片服务
    @param medical_doc_parser 病历与检验资料多模态解析引擎
    @param backend_context_client Java 后端只读上下文回调客户端
    @param consult_graph 已编译的 LangGraph 问诊状态图
    @param voice_asr_service 语音流式与整段转写服务
    @param voice_hotword_service 语音医疗热词内存词典与云端热词表同步服务
    @author xiaoqi
    @date 2026-12-04
    """

    settings: Settings
    milvus_store: MilvusStore
    embedding_service: EmbeddingService
    reranker_service: RerankerService
    llm_client: LlmClientService
    vlm_client: VlmClientService
    document_parser: DocumentParser
    medical_doc_parser: MedicalDocumentParser
    backend_context_client: BackendContextClient
    consult_graph: CompiledStateGraph
    voice_asr_service: VoiceAsrService
    voice_hotword_service: VoiceHotwordService


def create_container(settings: Settings) -> AppContainer:
    """
    组装应用依赖容器实例，并将底层服务注入 LangGraph 问诊状态图

    @param settings 全局运行时配置
    @return 组装完成的 AppContainer 容器实例
    @author xiaoqi
    @date 2026-12-04
    """
    # 1、初始化底层向量存储、向量化服务、大模型客户端、视觉客户端与医学文档解析器
    milvus_store = MilvusStore(settings)
    embedding_service = EmbeddingService(settings)
    reranker_service = RerankerService(settings)
    llm_client = LlmClientService(settings)
    vlm_client = VlmClientService(settings)
    document_parser = DocumentParser(
        chunk_size=settings.rag_chunk_size,
        chunk_overlap=settings.rag_chunk_overlap,
        allowed_root=settings.resolved_upload_root,
    )
    medical_doc_parser = MedicalDocumentParser(settings=settings, vlm_client=vlm_client)
    backend_context_client = BackendContextClient(settings)

    # 2、组装并编译医疗 RAG 状态图与语音识别服务
    consult_graph = build_consult_graph(
        milvus_store=milvus_store,
        embedding_service=embedding_service,
        llm_client=llm_client,
        settings=settings,
        medical_doc_parser=medical_doc_parser,
        reranker_service=reranker_service,
        backend_context_client=backend_context_client,
    )
    voice_hotword_service = VoiceHotwordService(settings)
    voice_asr_service = VoiceAsrService(settings, voice_hotword_service)
    return AppContainer(
        settings=settings,
        milvus_store=milvus_store,
        embedding_service=embedding_service,
        reranker_service=reranker_service,
        llm_client=llm_client,
        vlm_client=vlm_client,
        document_parser=document_parser,
        medical_doc_parser=medical_doc_parser,
        backend_context_client=backend_context_client,
        consult_graph=consult_graph,
        voice_asr_service=voice_asr_service,
        voice_hotword_service=voice_hotword_service,
    )


def get_container(request: Request) -> AppContainer:
    """
    从 FastAPI 应用状态读取依赖容器（未触发 lifespan 时按当前配置惰性创建）

    @param request 当前 HTTP 请求对象
    @return 应用级 AppContainer 容器实例
    @author xiaoqi
    @date 2026-12-04
    """
    container = getattr(request.app.state, "container", None)
    if container is None:
        container = create_container(get_settings())
        request.app.state.container = container
    return container


def get_milvus_store(
    container: Annotated[AppContainer, Depends(get_container)],
) -> MilvusStore:
    """
    注入 Milvus 知识库存储服务

    @param container 应用级依赖容器
    @return MilvusStore 实例
    @author xiaoqi
    @date 2026-12-04
    """
    return container.milvus_store


def get_embedding_service(
    container: Annotated[AppContainer, Depends(get_container)],
) -> EmbeddingService:
    """
    注入 Embedding 向量化服务

    @param container 应用级依赖容器
    @return EmbeddingService 实例
    @author xiaoqi
    @date 2026-12-04
    """
    return container.embedding_service


def get_llm_client(
    container: Annotated[AppContainer, Depends(get_container)],
) -> LlmClientService:
    """
    注入对话大模型客户端服务

    @param container 应用级依赖容器
    @return LlmClientService 实例
    @author xiaoqi
    @date 2026-12-04
    """
    return container.llm_client


def get_document_parser(
    container: Annotated[AppContainer, Depends(get_container)],
) -> DocumentParser:
    """
    注入医学文档解析与切片服务

    @param container 应用级依赖容器
    @return DocumentParser 实例
    @author xiaoqi
    @date 2026-12-04
    """
    return container.document_parser


def get_consult_graph(
    container: Annotated[AppContainer, Depends(get_container)],
) -> CompiledStateGraph:
    """
    注入已编译的 LangGraph 问诊状态图

    @param container 应用级依赖容器
    @return 已编译的 CompiledStateGraph 实例
    @author xiaoqi
    @date 2026-12-04
    """
    return container.consult_graph


def get_voice_asr_service(
    container: Annotated[AppContainer, Depends(get_container)],
) -> VoiceAsrService:
    """
    注入语音识别服务

    @param container 应用级依赖容器
    @return VoiceAsrService 实例
    @author xiaoqi
    @date 2026-12-07
    """
    return container.voice_asr_service


def get_voice_hotword_service(
    container: Annotated[AppContainer, Depends(get_container)],
) -> VoiceHotwordService:
    """
    注入语音医疗热词服务

    @param container 应用级依赖容器
    @return VoiceHotwordService 实例
    @author xiaoqi
    @date 2026-12-18
    """
    return container.voice_hotword_service


def get_vlm_client(
    container: Annotated[AppContainer, Depends(get_container)],
) -> VlmClientService:
    """
    注入多模态视觉模型客户端服务

    @param container 应用级依赖容器
    @return VlmClientService 实例
    @author xiaoqi
    @date 2026-12-15
    """
    return container.vlm_client


def get_medical_doc_parser(
    container: Annotated[AppContainer, Depends(get_container)],
) -> MedicalDocumentParser:
    """
    注入病历与检验资料多模态解析引擎

    @param container 应用级依赖容器
    @return MedicalDocumentParser 实例
    @author xiaoqi
    @date 2026-12-15
    """
    return container.medical_doc_parser


def get_reranker_service(
    container: Annotated[AppContainer, Depends(get_container)],
) -> RerankerService:
    """
    注入轻量语义重排服务

    @param container 应用级依赖容器
    @return RerankerService 实例
    @author xiaoqi
    @date 2026-12-20
    """
    return container.reranker_service


def get_settings_dep(
    container: Annotated[AppContainer, Depends(get_container)],
) -> Settings:
    """
    注入当前容器关联的全局配置实例

    @param container 应用级依赖容器
    @return Settings 实例
    @author xiaoqi
    @date 2026-12-15
    """
    return container.settings


# 导出内部鉴权依赖函数别名供路由声明使用
require_internal_token = verify_internal_token
