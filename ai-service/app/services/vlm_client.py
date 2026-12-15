"""
多模态视觉大模型客户端封装，基于 OpenAI 兼容视觉接口实现病历/化验单抽取与扫描件文字识别

@author xiaoqi
@date 2026-12-15
"""

import base64
import json
from typing import Any

from langchain_core.messages import HumanMessage, SystemMessage
from langchain_openai import ChatOpenAI

from app.core.config import Settings
from app.core.logging import get_logger
from app.prompts import load_prompt
from app.services.llm_client import extract_json_text

# 视觉模型客户端日志记录器
logger = get_logger(__name__)


class VlmClientService:
    """
    OpenAI 兼容多模态视觉模型（VLM）客户端封装，与文本大模型独立配置与降级

    @author xiaoqi
    @date 2026-12-15
    """

    def __init__(self, settings: Settings) -> None:
        """
        构造多模态视觉模型客户端实例

        @param settings 全局运行时配置实例
        @author xiaoqi
        @date 2026-12-15
        """
        self._settings = settings
        self._chat_model: ChatOpenAI | None = None

    @property
    def is_ready(self) -> bool:
        """
        当前是否已初始化真实多模态视觉模型客户端

        @return 已就绪返回 True，否则返回 False
        @author xiaoqi
        @date 2026-12-15
        """
        return self._chat_model is not None

    async def initialize(self) -> None:
        """
        在应用启动生命周期初始化异步多模态 ChatOpenAI 客户端

        @return None
        @author xiaoqi
        @date 2026-12-15
        """
        if not self._settings.has_vlm_credentials:
            self._chat_model = None
            logger.info("VLM 视觉服务处于离线 Mock 模式（未配置视觉模型凭证或 VLM_PROVIDER=mock）")
            return

        self._chat_model = ChatOpenAI(
            model=self._settings.vlm_model,
            api_key=self._settings.vlm_api_key,
            base_url=self._settings.vlm_base_url,
            timeout=self._settings.vlm_timeout_seconds,
            max_retries=1,
            temperature=0.1,
        )
        logger.info(
            "VLM 视觉客户端初始化完成: provider=%s model=%s",
            self._settings.vlm_provider,
            self._settings.vlm_model,
        )

    async def extract_from_image(
        self,
        image_jpeg_bytes: bytes,
        page_no: int,
        context_hint: str = "",
    ) -> dict[str, Any]:
        """
        调用多模态视觉模型对单页病历/化验单图像执行安全护栏分类与结构化抽取

        @param image_jpeg_bytes 预处理后的 JPEG 图像字节
        @param page_no 当前页码（从 1 开始）
        @param context_hint 可选的上下文提示（如资料标题与分类）
        @return 解析后的结构化 JSON 字典
        @author xiaoqi
        @date 2026-12-15
        """
        if self._chat_model is None:
            raise RuntimeError("当前未启用真实多模态视觉模型，无法执行图像解析")

        system_prompt = load_prompt("document_vlm_extract.txt")
        user_text = f"当前为第 {page_no} 页。"
        if context_hint.strip():
            user_text += f"用户标注背景：{context_hint.strip()}。"
        user_text += "请严格按约定 JSON 格式返回。"

        raw_text = await self._invoke_with_image(
            system_prompt=system_prompt,
            user_text=user_text,
            image_jpeg_bytes=image_jpeg_bytes,
        )
        parsed = json.loads(extract_json_text(raw_text))
        if not isinstance(parsed, dict):
            raise ValueError("VLM 返回结果不是合法 JSON 对象")
        return parsed

    async def extract_plain_text_from_image(self, image_jpeg_bytes: bytes, page_no: int) -> str:
        """
        调用多模态视觉模型识别扫描 PDF 页面中的纯文本内容，用于医学知识库向量化兜底

        @param image_jpeg_bytes 预处理后的 JPEG 图像字节
        @param page_no 当前页码（从 1 开始）
        @return 提取出的清晰纯文本或 Markdown 表格文本
        @author xiaoqi
        @date 2026-12-15
        """
        if self._chat_model is None:
            raise RuntimeError("当前未启用真实多模态视觉模型，无法识别扫描件文本")

        system_prompt = (
            "你是医学文献与科普指南文字转录助手。请忠实提取图像中的全部中文与英文正文内容，"
            "遇到表格请转为简洁的 Markdown 表格，无法辨认的模糊字迹标注 [模糊待核对]。"
            "仅输出提取出的原文，不要添加任何主观评价、诊断建议或额外说明。"
        )
        user_text = f"请忠实转录第 {page_no} 页医学文档正文内容："
        return (
            await self._invoke_with_image(
                system_prompt=system_prompt,
                user_text=user_text,
                image_jpeg_bytes=image_jpeg_bytes,
            )
        ).strip()

    async def _invoke_with_image(
        self,
        *,
        system_prompt: str,
        user_text: str,
        image_jpeg_bytes: bytes,
    ) -> str:
        """
        构造标准 OpenAI 多模态图文消息并异步调用模型

        @param system_prompt 系统指令文本
        @param user_text 用户指令文本
        @param image_jpeg_bytes JPEG 图像字节
        @return 模型响应文本内容
        @author xiaoqi
        @date 2026-12-15
        """
        assert self._chat_model is not None
        b64_str = base64.b64encode(image_jpeg_bytes).decode("ascii")
        data_url = f"data:image/jpeg;base64,{b64_str}"
        messages = [
            SystemMessage(content=system_prompt),
            HumanMessage(
                content=[
                    {"type": "text", "text": user_text},
                    {"type": "image_url", "image_url": {"url": data_url}},
                ]
            ),
        ]
        response = await self._chat_model.ainvoke(messages)
        content = response.content
        if isinstance(content, str):
            return content.strip()
        if isinstance(content, list):
            parts = [
                str(block.get("text") or "")
                for block in content
                if isinstance(block, dict) and block.get("text")
            ]
            return "\n".join(parts).strip()
        return str(content).strip()

    async def close(self) -> None:
        """
        释放多模态视觉模型客户端引用

        @return None
        @author xiaoqi
        @date 2026-12-15
        """
        self._chat_model = None
