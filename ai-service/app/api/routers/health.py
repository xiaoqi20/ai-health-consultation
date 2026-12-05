"""
服务存活健康检查路由

@author xiaoqi
@date 2026-12-04
"""

from typing import Annotated

from fastapi import APIRouter, Depends

from app.core.config import Settings, get_settings
from app.schemas.common import HealthCheckResponse

# 健康检查路由分组实例
router = APIRouter(tags=["服务健康检查"])


@router.get("/health", response_model=HealthCheckResponse, response_model_by_alias=True)
async def health_check(
    settings: Annotated[Settings, Depends(get_settings)],
) -> HealthCheckResponse:
    """
    公开探针接口，用于本机或容器检测服务存活状态

    @param settings 全局运行时配置
    @return 健康检查响应视图
    @author xiaoqi
    @date 2026-12-04
    """
    return HealthCheckResponse(
        status="ok",
        service=settings.app_name,
        version=settings.app_version,
        provider=settings.ai_provider,
    )
