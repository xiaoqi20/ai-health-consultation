"""
语音医疗热词内存词典与百炼云端热词表同步服务（支持运行期热更新，不依赖本地磁盘持久化）

@author xiaoqi
@date 2026-12-18
"""

import threading
from typing import Any

import httpx

from app.core.config import Settings
from app.core.logging import get_logger
from app.schemas.voice import (
    VoiceHotwordItem,
    VoiceHotwordSyncResponse,
)

# 模块日志记录器（禁止记录识别文本原文与密钥）
logger = get_logger(__name__)

# 百炼定制热词 HTTP API 默认端点（可配置为业务空间专属域名）
DEFAULT_VOCABULARY_API_URL = "https://dashscope.aliyuncs.com/api/v1/services/audio/asr/customization"

# 调用云端热词表管理接口的超时秒数
VOCABULARY_API_TIMEOUT_SECONDS = 10.0


class VoiceHotwordService:
    """
    语音医疗热词运行期词典服务：维护识别后同音纠错词典与识别前云端热词表标识

    @param _settings 全局运行时配置
    @param _lock 词典与云端热词表标识读写锁
    @param _replacements 有序替换规则（误识变体 -> 标准医学术语）
    @param _vocabulary_id 当前生效的云端热词表标识
    @author xiaoqi
    @date 2026-12-18
    """

    def __init__(self, settings: Settings) -> None:
        self._settings = settings
        self._lock = threading.Lock()
        self._replacements: tuple[tuple[str, str], ...] = ()
        self._vocabulary_id: str = ""

    @property
    def vocabulary_id(self) -> str:
        """
        获取当前生效的云端热词表标识（优先动态同步结果，未同步时回退静态配置）

        @return 云端热词表标识，未配置时返回空字符串
        @author xiaoqi
        @date 2026-12-18
        """
        with self._lock:
            dynamic_id = self._vocabulary_id.strip()
        return dynamic_id or self._settings.asr_vocabulary_id.strip()

    def replace_hotwords(
        self,
        items: list[VoiceHotwordItem],
        vocabulary_id: str | None = None,
    ) -> tuple[int, int]:
        """
        全量替换内存纠错词典，并按需更新云端热词表标识

        @param items 已启用的医疗热词条目列表
        @param vocabulary_id 云端热词表标识（为空或 None 时不覆盖现有标识）
        @return (生效热词条数, 生效误识变体规则条数)
        @author xiaoqi
        @date 2026-12-18
        """
        corrections: dict[str, str] = {}
        applied_terms = 0
        for item in items:
            term = item.term.strip()
            if not term:
                continue
            applied_terms += 1
            for alias in item.aliases:
                normalized_alias = alias.strip()
                if normalized_alias and normalized_alias != term:
                    corrections[normalized_alias] = term

        # 长变体优先替换，避免短变体提前命中导致长词残留
        ordered = tuple(
            sorted(corrections.items(), key=lambda pair: len(pair[0]), reverse=True)
        )
        with self._lock:
            self._replacements = ordered
            if vocabulary_id is not None and vocabulary_id.strip():
                self._vocabulary_id = vocabulary_id.strip()
        return applied_terms, len(ordered)

    def apply_correction(self, text: str) -> str:
        """
        对识别输出文本应用当前内存热词同音纠错

        @param text 原始识别文本
        @return 纠错后的文本
        @author xiaoqi
        @date 2026-12-18
        """
        if not text:
            return ""
        replacements = self._replacements
        corrected = text
        for wrong, right in replacements:
            if wrong in corrected:
                corrected = corrected.replace(wrong, right)
        return corrected

    async def sync_vocabulary(
        self,
        items: list[VoiceHotwordItem],
        vocabulary_id: str | None = None,
    ) -> VoiceHotwordSyncResponse:
        """
        将已启用热词同步至百炼云端热词表（已存在标识则更新，否则新建），并刷新内存热词词典

        @param items 已启用的医疗热词条目列表
        @param vocabulary_id 持久化的云端热词表标识（可选）
        @return 云端热词表同步结果
        @author xiaoqi
        @date 2026-12-18
        """
        terms: dict[str, dict[str, Any]] = {}
        for item in items:
            term = item.term.strip()
            if term:
                terms[term] = {
                    "text": term,
                    "weight": min(5, max(1, item.weight)),
                    "lang": "zh",
                }
        vocabulary = list(terms.values())
        if not vocabulary:
            return VoiceHotwordSyncResponse(
                synced=False,
                vocabulary_id=self.vocabulary_id or None,
                provider="unavailable",
                message="当前没有已启用的医疗热词，请先维护并启用热词后再同步",
                count=0,
                degraded=False,
            )

        api_key = self._settings.asr_api_key.strip()
        if not api_key:
            return VoiceHotwordSyncResponse(
                synced=False,
                vocabulary_id=self.vocabulary_id or None,
                provider="unavailable",
                message="未配置云端语音识别密钥，无法同步百炼云端热词表（本地纠错词典已生效）",
                count=len(vocabulary),
                degraded=True,
            )

        existing_id = (vocabulary_id or "").strip() or self.vocabulary_id
        target_model = self._settings.asr_model.strip() or "fun-asr-realtime"
        try:
            synced_id = ""
            if existing_id:
                try:
                    await self._post_vocabulary(
                        api_key,
                        {
                            "model": "speech-biasing",
                            "input": {
                                "action": "update_vocabulary",
                                "vocabulary_id": existing_id,
                                "vocabulary": vocabulary,
                            },
                        },
                    )
                    synced_id = existing_id
                except Exception as ex:
                    # 远端热词表可能已被删除或状态不可用，回退为重新创建
                    logger.warning("更新云端热词表失败，尝试重新创建: errType=%s", type(ex).__name__)
            if not synced_id:
                created = await self._post_vocabulary(
                    api_key,
                    {
                        "model": "speech-biasing",
                        "input": {
                            "action": "create_vocabulary",
                            "target_model": target_model,
                            "prefix": self._normalize_prefix(self._settings.asr_vocabulary_prefix),
                            "vocabulary": vocabulary,
                        },
                    },
                )
                output = created.get("output") if isinstance(created, dict) else None
                synced_id = str((output or {}).get("vocabulary_id") or "").strip()
                if not synced_id:
                    raise RuntimeError("云端热词表创建响应缺少 vocabulary_id")

            self.replace_hotwords(items, synced_id)
            return VoiceHotwordSyncResponse(
                synced=True,
                vocabulary_id=synced_id,
                provider="dashscope",
                message=f"已同步 {len(vocabulary)} 个医疗热词至百炼云端热词表",
                count=len(vocabulary),
                degraded=False,
            )
        except Exception as ex:
            logger.warning("百炼云端热词表同步失败: errType=%s", type(ex).__name__)
            return VoiceHotwordSyncResponse(
                synced=False,
                vocabulary_id=self.vocabulary_id or None,
                provider="dashscope",
                message="百炼云端热词表同步失败，请检查语音识别密钥、业务空间配置与网络后重试",
                count=len(vocabulary),
                degraded=True,
            )

    async def _post_vocabulary(self, api_key: str, payload: dict[str, Any]) -> dict[str, Any]:
        """
        调用百炼定制热词 HTTP API 并校验返回状态

        @param api_key 语音识别访问密钥
        @param payload 热词表管理请求体
        @return 解析后的 JSON 响应字典
        @author xiaoqi
        @date 2026-12-18
        """
        url = self._settings.asr_vocabulary_api_url.strip() or DEFAULT_VOCABULARY_API_URL
        headers = {
            "Authorization": f"Bearer {api_key}",
            "Content-Type": "application/json",
        }
        async with httpx.AsyncClient(timeout=VOCABULARY_API_TIMEOUT_SECONDS) as client:
            response = await client.post(url, headers=headers, json=payload)
        try:
            data = response.json()
        except Exception:
            data = {}
        if not isinstance(data, dict):
            data = {}
        if response.status_code >= 400 or data.get("code"):
            message = str(data.get("message") or "")
            raise RuntimeError(f"HTTP {response.status_code}: {message}")
        return data

    @staticmethod
    def _normalize_prefix(raw_prefix: str) -> str:
        """
        规范化云端热词表自定义前缀（仅保留小写字母与数字，最长 10 位）

        @param raw_prefix 原始前缀配置
        @return 合规前缀字符串
        @author xiaoqi
        @date 2026-12-18
        """
        cleaned = "".join(
            ch.lower()
            for ch in raw_prefix.strip()
            if ch.isascii() and ch.isalnum()
        )[:10]
        return cleaned or "aihealth"
