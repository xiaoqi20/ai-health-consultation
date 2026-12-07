"""
内部接口请求头鉴权校验底座

@author xiaoqi
@date 2026-12-04
"""

import hmac
from typing import Annotated

from fastapi import Depends, Header, HTTPException, status

from app.core.config import Settings, get_settings

# 内部服务间共享鉴权请求头名称
INTERNAL_TOKEN_HEADER = "X-Internal-Token"


def is_valid_internal_token(settings: Settings, provided_token: str | None) -> tuple[bool, int, str]:
    """
    纯令牌校验函数，供 HTTP 路由依赖与 WebSocket 握手鉴权共同复用

    @param settings 全局运行时配置
    @param provided_token 调用方传入的内部鉴权令牌
    @return (是否通过, 建议 HTTP 状态码, 拒绝原因)
    @author xiaoqi
    @date 2026-12-07
    """
    expected_token = settings.ai_internal_token.strip()
    token = (provided_token or "").strip()
    if not expected_token or not token:
        return False, status.HTTP_401_UNAUTHORIZED, "缺少或未配置有效的内部服务鉴权令牌"
    if not hmac.compare_digest(token, expected_token):
        return False, status.HTTP_403_FORBIDDEN, "内部服务鉴权令牌校验不通过"
    return True, status.HTTP_200_OK, ""


async def verify_internal_token(
    settings: Annotated[Settings, Depends(get_settings)],
    x_internal_token: Annotated[str | None, Header(alias=INTERNAL_TOKEN_HEADER)] = None,
) -> str:
    """
    校验内部调用方请求头中的共享令牌，未配置或校验失败时一律拒绝访问

    @param settings 全局运行时配置
    @param x_internal_token 请求头传入的内部鉴权令牌
    @return 校验通过后的共享令牌字符串
    @author xiaoqi
    @date 2026-12-04
    """
    ok, error_status, detail = is_valid_internal_token(settings, x_internal_token)
    if not ok:
        raise HTTPException(status_code=error_status, detail=detail)
    return (x_internal_token or "").strip()
