"""对话大模型客户端封装骨架（Phase 4.1 / 4.3 实现）。"""

from typing import TypeVar

from pydantic import BaseModel

from app.core.config import Settings

TModel = TypeVar("TModel", bound=BaseModel)


class LlmClientService:
    """OpenAI 兼容 ChatModel 客户端骨架，预留结构化输出与离线降级分支。"""

    def __init__(self, settings: Settings) -> None:
        self._settings = settings

    async def initialize(self) -> None:
        """应用启动生命周期预留的 ChatModel 初始化钩子。"""
        return None

    async def generate_text(self, system_prompt: str, user_prompt: str) -> str:
        """执行基础对话文本生成。"""
        raise NotImplementedError("TODO(Phase 4.3): 待实现对话模型文本生成与 mock 分支")

    async def generate_structured(
        self,
        system_prompt: str,
        user_prompt: str,
        output_schema: type[TModel],
    ) -> TModel:
        """执行强类型 Pydantic 结构化输出生成。"""
        raise NotImplementedError("TODO(Phase 4.3): 待实现结构化健康参考输出生成")

    async def close(self) -> None:
        """应用关闭生命周期预留的资源释放钩子。"""
        return None
