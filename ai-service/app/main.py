"""
AI 健康问诊与医疗 RAG 微服务 FastAPI 应用入口

@author xiaoqi
@date 2026-12-04
"""

from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from fastapi import FastAPI, Request, status
from fastapi.responses import JSONResponse

from app.api.deps import create_container
from app.api.routers import consult, documents, evaluation, health, rag, voice
from app.core.config import get_settings
from app.core.logging import get_logger, setup_logging
from app.schemas.common import ApiErrorResponse
from app.services.seed_loader import load_seed_documents

# 应用入口模块日志记录器
logger = get_logger(__name__)


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    """
    统一管理底层向量库、模型客户端、初始科普种子与状态图的生命周期

    @param app FastAPI 应用实例
    @return 异步生命周期上下文迭代器
    @author xiaoqi
    @date 2026-12-04
    """
    # 1、读取运行时配置并初始化脱敏日志系统
    settings = get_settings()
    setup_logging(settings.log_level)

    # 2、组装依赖容器并按序初始化向量存储、向量化服务与大模型/视觉模型客户端
    container = create_container(settings)
    await container.milvus_store.initialize()
    await container.embedding_service.initialize()
    await container.reranker_service.initialize()
    await container.llm_client.initialize()
    await container.vlm_client.initialize()
    await container.backend_context_client.initialize()

    # 3、离线内存检索引擎空库启动时自动加载初始医学科普种子文档
    if container.milvus_store.backend_mode == "memory" and container.milvus_store.count_chunks() == 0:
        await load_seed_documents(
            parser=container.document_parser,
            embeddings=container.embedding_service,
            milvus_store=container.milvus_store,
        )

    app.state.container = container

    logger.info(
        "ai-service 启动完成: version=%s provider=%s storeMode=%s",
        settings.app_version,
        settings.ai_provider,
        container.milvus_store.backend_mode,
    )
    try:
        yield
    finally:
        # 4、服务关闭时逆序优雅释放客户端与向量存储资源
        await container.backend_context_client.close()
        await container.vlm_client.close()
        await container.llm_client.close()
        await container.reranker_service.close()
        await container.embedding_service.close()
        await container.milvus_store.close()
        logger.info("ai-service 资源已释放")


def create_app() -> FastAPI:
    """
    创建并装配 FastAPI 应用实例

    @return 配置完成全局异常与路由的 FastAPI 实例
    @author xiaoqi
    @date 2026-12-04
    """
    # 1、初始化 FastAPI 应用元信息与生命周期管理器
    settings = get_settings()
    application = FastAPI(
        title="AI 健康问诊与医疗 RAG 服务",
        version=settings.app_version,
        lifespan=lifespan,
    )

    @application.exception_handler(NotImplementedError)
    async def handle_not_implemented(
        request: Request,
        exc: NotImplementedError,
    ) -> JSONResponse:
        """
        统一转换未实现异常为 HTTP 501 JSON 响应

        @param request 当前 HTTP 请求对象
        @param exc 未实现异常实例
        @return 标准化 501 JSON 响应
        @author xiaoqi
        @date 2026-12-04
        """
        _ = request
        payload = ApiErrorResponse(
            code=50100,
            detail=str(exc) or "当前接口尚未实现",
        )
        return JSONResponse(
            status_code=status.HTTP_501_NOT_IMPLEMENTED,
            content=payload.model_dump(by_alias=True),
        )

    # 2、挂载健康检查、AI 问诊内部网关、文档解析、RAG 知识库与语音转写路由
    application.include_router(health.router)
    application.include_router(consult.router)
    application.include_router(documents.router)
    application.include_router(rag.router)
    application.include_router(evaluation.router)
    application.include_router(voice.router)
    return application


# 默认导出的 ASGI 应用实例
app = create_app()
