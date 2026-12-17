"""
对话大模型客户端封装，基于 LCEL 实现异步文本与结构化输出生成

@author xiaoqi
@date 2026-12-04
"""

import json
import re
from collections.abc import AsyncIterator
from typing import Any, TypeVar

from langchain_core.output_parsers import StrOutputParser
from langchain_core.prompts import ChatPromptTemplate
from langchain_openai import ChatOpenAI
from pydantic import BaseModel

from app.core.config import Settings
from app.core.logging import get_logger

# 大模型客户端模块日志记录器
logger = get_logger(__name__)

# 结构化输出泛型约束类型变量
TModel = TypeVar("TModel", bound=BaseModel)

# 提取 Markdown 代码块内 JSON 对象的匹配正则
_JSON_BLOCK_RE = re.compile(r"```(?:json)?\s*(\{.*\})\s*```", re.DOTALL)


def extract_json_text(raw_text: str) -> str:
    """
    从大模型或视觉模型原始回复中剥离 Markdown 代码块并截取 JSON 主体字符串

    @param raw_text 模型返回的原始字符串
    @return 提取出的合法 JSON 候选字符串
    @author xiaoqi
    @date 2026-12-15
    """
    cleaned = raw_text.strip()
    block_match = _JSON_BLOCK_RE.search(cleaned)
    if block_match:
        return block_match.group(1).strip()
    if not cleaned.startswith("{"):
        start = cleaned.find("{")
        end = cleaned.rfind("}")
        if start != -1 and end > start:
            return cleaned[start : end + 1]
    return cleaned


class LlmClientService:
    """
    OpenAI 兼容 ChatModel 客户端封装，支持结构化输出与优雅回退

    @author xiaoqi
    @date 2026-12-04
    """

    def __init__(self, settings: Settings) -> None:
        """
        构造对话大模型客户端封装实例

        @param settings 全局运行时配置
        @author xiaoqi
        @date 2026-12-04
        """
        self._settings = settings
        self._chat_model: ChatOpenAI | None = None

    @property
    def is_ready(self) -> bool:
        """
        当前是否已初始化真实大模型客户端

        @return 已就绪返回 True，否则返回 False
        @author xiaoqi
        @date 2026-12-04
        """
        return self._chat_model is not None

    async def initialize(self) -> None:
        """
        在应用启动生命周期初始化异步 ChatOpenAI 客户端

        @return None
        @author xiaoqi
        @date 2026-12-04
        """
        if not self._settings.has_llm_credentials:
            self._chat_model = None
            logger.info("LLM 服务处于离线 Mock 模式（未配置大模型凭证或 AI_PROVIDER=mock）")
            return

        # 1、仅在具备推理模型思考强度配置时透传 reasoning_effort 并省略 temperature，避免抑制思考输出
        reasoning_effort = self._settings.llm_reasoning_effort.strip()
        client_kwargs: dict[str, Any] = {
            "model": self._settings.llm_model,
            "api_key": self._settings.llm_api_key,
            "base_url": self._settings.llm_base_url,
            "timeout": self._settings.llm_timeout_seconds,
            "max_retries": 1,
        }
        if reasoning_effort:
            client_kwargs["reasoning_effort"] = reasoning_effort
        else:
            client_kwargs["temperature"] = 0.2

        self._chat_model = ChatOpenAI(**client_kwargs)
        logger.info(
            "LLM 客户端初始化完成: provider=%s model=%s reasoningEffort=%s",
            self._settings.ai_provider,
            self._settings.llm_model,
            reasoning_effort or "default",
        )

    async def generate_text(self, system_prompt: str, user_prompt: str) -> str:
        """
        使用现代 LCEL 管道执行异步对话文本生成

        @param system_prompt 系统角色约束提示词
        @param user_prompt 用户输入提示词
        @return 生成的纯文本回复内容
        @author xiaoqi
        @date 2026-12-04
        """
        if self._chat_model is None:
            raise RuntimeError("当前未启用真实大模型客户端，无法执行在线生成")

        prompt = ChatPromptTemplate.from_messages(
            [
                ("system", "{system_prompt}"),
                ("human", "{user_prompt}"),
            ]
        )
        chain = prompt | self._chat_model | StrOutputParser()
        result = await chain.ainvoke(
            {
                "system_prompt": system_prompt,
                "user_prompt": user_prompt,
            }
        )
        return result.strip()

    async def stream_text(self, system_prompt: str, user_prompt: str) -> AsyncIterator[str]:
        """
        使用 LCEL 管道执行异步流式文本生成，逐块产出模型增量文本

        @param system_prompt 系统角色约束提示词
        @param user_prompt 用户输入提示词
        @return 模型增量文本异步迭代器
        @author xiaoqi
        @date 2026-12-16
        """
        if self._chat_model is None:
            raise RuntimeError("当前未启用真实大模型客户端，无法执行流式生成")

        prompt = ChatPromptTemplate.from_messages(
            [
                ("system", "{system_prompt}"),
                ("human", "{user_prompt}"),
            ]
        )
        chain = prompt | self._chat_model | StrOutputParser()
        async for chunk in chain.astream(
            {
                "system_prompt": system_prompt,
                "user_prompt": user_prompt,
            }
        ):
            if chunk:
                yield chunk

    async def generate_structured(
        self,
        system_prompt: str,
        user_prompt: str,
        output_schema: type[TModel],
    ) -> TModel:
        """
        执行 Pydantic v2 强类型结构化输出，原生模式不兼容时回退 JSON 解析校验

        @param system_prompt 系统角色约束提示词
        @param user_prompt 用户输入提示词
        @param output_schema 目标 Pydantic v2 输出模型类
        @return 校验通过的结构化模型实例
        @author xiaoqi
        @date 2026-12-04
        """
        if self._chat_model is None:
            raise RuntimeError("当前未启用真实大模型客户端，无法执行结构化生成")

        prompt = ChatPromptTemplate.from_messages(
            [
                ("system", "{system_prompt}"),
                ("human", "{user_prompt}"),
            ]
        )
        try:
            # 1、优先尝试模型原生结构化输出能力
            structured_model = self._chat_model.with_structured_output(output_schema)
            chain = prompt | structured_model
            result = await chain.ainvoke(
                {
                    "system_prompt": system_prompt,
                    "user_prompt": user_prompt,
                }
            )
            if isinstance(result, output_schema):
                return result
            return output_schema.model_validate(result)
        except Exception as primary_exc:
            # 2、部分兼容端点不支持原生工具/结构化模式时，降级为纯 JSON 提示词输出并校验
            logger.warning("原生 structured_output 调用失败，尝试纯 JSON 回退解析: %s", primary_exc)
            schema_fields = list(output_schema.model_fields.keys())
            json_instruction = (
                f"{system_prompt}\n\n"
                f"请严格输出一个合法的 JSON 对象，必须且仅包含以下字段：{json.dumps(schema_fields, ensure_ascii=False)}。"
                "不要输出任何额外说明文字。"
            )
            raw_text = await self.generate_text(json_instruction, user_prompt)
            return self._parse_json_output(raw_text, output_schema)

    @staticmethod
    def _parse_json_output(raw_text: str, output_schema: type[TModel]) -> TModel:
        """
        从模型响应文本中提取 JSON 并使用 Pydantic v2 校验

        @param raw_text 模型返回的原始字符串
        @param output_schema 目标 Pydantic v2 输出模型类
        @return 校验通过的结构化模型实例
        @author xiaoqi
        @date 2026-12-04
        """
        cleaned = extract_json_text(raw_text)
        return output_schema.model_validate_json(cleaned)

    async def close(self) -> None:
        """
        释放对话模型客户端引用

        @return None
        @author xiaoqi
        @date 2026-12-04
        """
        self._chat_model = None
