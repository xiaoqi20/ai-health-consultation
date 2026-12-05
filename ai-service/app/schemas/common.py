"""
跨接口共享的基础响应与驼峰序列化基类

@author xiaoqi
@date 2026-12-04
"""

from pydantic import BaseModel, ConfigDict, Field
from pydantic.alias_generators import to_camel


class CamelModel(BaseModel):
    """
    统一启用驼峰别名序列化与按原字段名赋值能力，严格对齐 Java 后端 JSON 契约

    @param model_config Pydantic 驼峰别名与空白裁剪配置
    @author xiaoqi
    @date 2026-12-04
    """

    model_config = ConfigDict(
        alias_generator=to_camel,
        populate_by_name=True,
        str_strip_whitespace=True,
    )


class HealthCheckResponse(CamelModel):
    """
    服务健康检查响应模型

    @param status 服务存活状态标识
    @param service 微服务名称
    @param version 微服务版本号
    @param provider 当前配置的 AI 执行提供模式
    @author xiaoqi
    @date 2026-12-04
    """

    status: str = Field(default="ok", description="服务存活状态")
    service: str = Field(..., description="服务名称")
    version: str = Field(..., description="服务版本号")
    provider: str = Field(..., description="当前配置的 AI 执行提供模式")


class ApiErrorResponse(CamelModel):
    """
    全局统一异常响应模型

    @param code 异常业务状态码
    @param detail 面向内部调用方的异常说明
    @author xiaoqi
    @date 2026-12-04
    """

    code: int = Field(..., description="异常状态码")
    detail: str = Field(..., description="面向内部调用方的异常说明")
