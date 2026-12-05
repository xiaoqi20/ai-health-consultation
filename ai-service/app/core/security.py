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
    # 1、规范化服务端预期密钥与请求头传入令牌
    expected_token = settings.ai_internal_token.strip()
    provided_token = (x_internal_token or "").strip()

    # 2、服务端未配置或请求头缺失令牌时拒绝访问
    if not expected_token or not provided_token:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="缺少或未配置有效的内部服务鉴权令牌",
        )

    # 3、使用常量时间比较校验令牌有效性，防止时序攻击
    if not hmac.compare_digest(provided_token, expected_token):
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="内部服务鉴权令牌校验不通过",
        )

    return provided_token
