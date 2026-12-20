"""
Java 业务后端内部只读上下文异步回调客户端（严守不直连数据库边界）

@author xiaoqi
@date 2026-12-20
"""

from typing import Any

import httpx

from app.core.config import Settings
from app.core.logging import get_logger
from app.core.security import INTERNAL_TOKEN_HEADER

# 后端只读上下文客户端模块日志记录器
logger = get_logger(__name__)


class BackendContextClient:
    """
    通过 X-Internal-Token 只读回调 Java 后端 /internal/ai/context/** 聚合个人健康与公共医疗资源上下文

    @author xiaoqi
    @date 2026-12-20
    """

    def __init__(self, settings: Settings) -> None:
        """
        构造内部只读上下文客户端实例

        @param settings 全局运行时配置
        @author xiaoqi
        @date 2026-12-20
        """
        self._base_url = settings.backend_base_url.strip().rstrip("/")
        self._internal_token = settings.ai_internal_token.strip()
        self._provider = settings.ai_provider.strip().lower()
        self._timeout = float(settings.backend_tool_timeout_seconds)
        self._client: httpx.AsyncClient | None = None

    @property
    def is_ready(self) -> bool:
        """
        判断客户端是否具备在线回调条件（mock 离线模式不主动请求后端）

        @return True 表示可回调 Java 内部只读上下文接口
        @author xiaoqi
        @date 2026-12-20
        """
        return bool(self._base_url) and bool(self._internal_token) and self._provider != "mock"

    async def initialize(self) -> None:
        """
        在应用启动生命周期初始化可复用的异步 HTTP 连接池

        @return None
        @author xiaoqi
        @date 2026-12-20
        """
        if not self.is_ready:
            self._client = None
            return
        self._client = httpx.AsyncClient(
            base_url=self._base_url,
            timeout=self._timeout,
            headers={INTERNAL_TOKEN_HEADER: self._internal_token},
        )
        logger.info("后端只读上下文客户端初始化完成: baseUrl=%s timeout=%ss", self._base_url, self._timeout)

    async def close(self) -> None:
        """
        释放底层异步 HTTP 连接池资源

        @return None
        @author xiaoqi
        @date 2026-12-20
        """
        if self._client is not None:
            await self._client.aclose()
            self._client = None

    async def _get_data(self, path: str, params: dict[str, Any]) -> dict[str, Any]:
        """
        发起内部只读 GET 请求并解包 Java 统一响应体

        @param path 相对后端根路径的只读端点路径
        @param params 过滤空值后的查询参数字典
        @return 解包后的 data 字典
        @author xiaoqi
        @date 2026-12-20
        """
        clean_params = {k: v for k, v in params.items() if v is not None and v != ""}
        client = self._client
        owned_client = False
        if client is None:
            if not self.is_ready:
                raise RuntimeError("后端只读上下文客户端未就绪或处于 mock 模式")
            client = httpx.AsyncClient(
                base_url=self._base_url,
                timeout=self._timeout,
                headers={INTERNAL_TOKEN_HEADER: self._internal_token},
            )
            owned_client = True

        try:
            resp = await client.get(path, params=clean_params)
            if resp.status_code != 200:
                raise RuntimeError(f"内部上下文接口返回异常状态码: {resp.status_code}")
            payload = resp.json()
            if not isinstance(payload, dict) or payload.get("code") != 0:
                raise RuntimeError(f"内部上下文接口返回业务异常: code={payload.get('code') if isinstance(payload, dict) else 'invalid'}")
            data = payload.get("data")
            return data if isinstance(data, dict) else {}
        finally:
            if owned_client:
                await client.aclose()

    async def get_health_metrics(self, user_id: int) -> dict[str, Any]:
        """
        查询指定患者近期有效体征指标与健康预警摘要

        @param user_id 由后端可信上下文注入的患者标识
        @return 脱敏体征与预警上下文
        @author xiaoqi
        @date 2026-12-20
        """
        return await self._get_data("/internal/ai/context/health-metrics", {"userId": user_id})

    async def get_active_medications(self, user_id: int) -> dict[str, Any]:
        """
        查询指定患者当前在服药物清单摘要

        @param user_id 由后端可信上下文注入的患者标识
        @return 脱敏在服药物上下文
        @author xiaoqi
        @date 2026-12-20
        """
        return await self._get_data("/internal/ai/context/medications", {"userId": user_id})

    async def search_history_docs(self, user_id: int, keyword: str = "") -> dict[str, Any]:
        """
        检索指定患者已完成解析的历史健康资料脱敏摘要

        @param user_id 由后端可信上下文注入的患者标识
        @param keyword 可选关键词
        @return 脱敏历史资料上下文
        @author xiaoqi
        @date 2026-12-20
        """
        return await self._get_data(
            "/internal/ai/context/history-docs",
            {"userId": user_id, "keyword": keyword.strip()},
        )

    async def match_care_resources(
        self,
        department: str = "",
        keyword: str = "",
        city: str = "",
    ) -> dict[str, Any]:
        """
        查询公开推荐专家与医院目录（无需个人健康档案授权）

        @param department 可选科室名称
        @param keyword 可选关键词
        @param city 可选城市名称
        @return 专家与医院公开摘要
        @author xiaoqi
        @date 2026-12-20
        """
        return await self._get_data(
            "/internal/ai/context/care-resources",
            {
                "department": department.strip(),
                "keyword": keyword.strip(),
                "city": city.strip(),
            },
        )
