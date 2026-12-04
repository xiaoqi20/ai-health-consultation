"""内部接口请求头鉴权校验底座。"""

import hmac
from typing import Annotated

from fastapi import Depends, Header, HTTPException, status

from app.core.config import Settings, get_settings

INTERNAL_TOKEN_HEADER = "X-Internal-Token"


async def verify_internal_token(
    settings: Annotated[Settings, Depends(get_settings)],
    x_internal_token: Annotated[str | None, Header(alias=INTERNAL_TOKEN_HEADER)] = None,
) -> str:
    """校验内部调用方请求头中的共享令牌，未配置或校验失败时一律拒绝访问。"""
    expected_token = settings.ai_internal_token.strip()
    provided_token = (x_internal_token or "").strip()

    if not expected_token or not provided_token:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="缺少或未配置有效的内部服务鉴权令牌",
        )

    if not hmac.compare_digest(provided_token, expected_token):
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="内部服务鉴权令牌校验不通过",
        )

    return provided_token
