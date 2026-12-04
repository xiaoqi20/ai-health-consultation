"""pytest 异步测试夹具配置。"""

from collections.abc import AsyncIterator

import pytest
import pytest_asyncio
from httpx import ASGITransport, AsyncClient

from app.core.config import get_settings
from app.main import create_app

TEST_INTERNAL_TOKEN = "pytest-internal-token-2026"


@pytest_asyncio.fixture
async def client(monkeypatch: pytest.MonkeyPatch) -> AsyncIterator[AsyncClient]:
    """构建带独立内部鉴权环境变量与 lifespan 生命周期的异步测试客户端。"""
    monkeypatch.setenv("AI_PROVIDER", "mock")
    monkeypatch.setenv("AI_INTERNAL_TOKEN", TEST_INTERNAL_TOKEN)
    get_settings.cache_clear()

    app = create_app()
    async with app.router.lifespan_context(app):
        transport = ASGITransport(app=app)
        async with AsyncClient(transport=transport, base_url="http://test") as async_client:
            yield async_client

    get_settings.cache_clear()


@pytest_asyncio.fixture
async def unconfigured_client(monkeypatch: pytest.MonkeyPatch) -> AsyncIterator[AsyncClient]:
    """构建未配置内部共享令牌的测试客户端，用于校验默认拒绝策略。"""
    monkeypatch.setenv("AI_PROVIDER", "mock")
    monkeypatch.setenv("AI_INTERNAL_TOKEN", "")
    get_settings.cache_clear()

    app = create_app()
    async with app.router.lifespan_context(app):
        transport = ASGITransport(app=app)
        async with AsyncClient(transport=transport, base_url="http://test") as async_client:
            yield async_client

    get_settings.cache_clear()
