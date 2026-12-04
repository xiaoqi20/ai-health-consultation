"""AI 健康问诊与医疗 RAG 微服务 FastAPI 应用入口。"""

from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from fastapi import FastAPI, Request, status
from fastapi.responses import JSONResponse

from app.api.deps import create_container
from app.api.routers import consult, health, rag
from app.core.config import get_settings
from app.core.logging import get_logger, setup_logging
from app.schemas.common import ApiErrorResponse

logger = get_logger(__name__)


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    """统一管理底层向量库、模型客户端与状态图的初始化和优雅关闭。"""
    settings = get_settings()
    setup_logging(settings.log_level)

    container = create_container(settings)
    await container.milvus_store.initialize()
    await container.embedding_service.initialize()
    await container.llm_client.initialize()
    app.state.container = container

    logger.info(
        "ai-service 骨架启动完成: version=%s provider=%s",
        settings.app_version,
        settings.ai_provider,
    )
    try:
        yield
    finally:
        await container.llm_client.close()
        await container.embedding_service.close()
        await container.milvus_store.close()
        logger.info("ai-service 骨架资源已释放")


def create_app() -> FastAPI:
    """创建并装配 FastAPI 应用实例。"""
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
        """统一将尚未实现业务逻辑的骨架占位异常转换为 HTTP 501 JSON 响应。"""
        _ = request
        payload = ApiErrorResponse(
            code=50100,
            detail=str(exc) or "当前接口处于 Phase 4 骨架阶段，业务逻辑尚未实现",
        )
        return JSONResponse(
            status_code=status.HTTP_501_NOT_IMPLEMENTED,
            content=payload.model_dump(by_alias=True),
        )

    application.include_router(health.router)
    application.include_router(consult.router)
    application.include_router(rag.router)
    return application


app = create_app()
