"""
应用环境变量与运行时配置底座

@author xiaoqi
@date 2026-12-04
"""

from functools import lru_cache

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """
    全局运行配置，统一从环境变量及根目录或本目录配置文件读取

    @param model_config 配置加载规则（环境文件优先级与忽略多余项）
    @param app_name 微服务名称
    @param app_version 微服务版本号
    @param host 默认监听地址（仅限本机回环）
    @param port 默认监听端口
    @param ai_provider 模型执行模式（mock / openai / rag）
    @param ai_internal_token Java 业务网关与 AI 服务之间的内部鉴权共享密钥
    @param llm_base_url OpenAI 兼容对话大模型服务地址
    @param llm_api_key 对话大模型访问密钥
    @param llm_model 对话大模型名称
    @param embedding_base_url Embedding 向量模型服务地址
    @param embedding_api_key Embedding 向量模型密钥
    @param embedding_model Embedding 模型名称
    @param embedding_dim 稠密向量维度
    @param milvus_uri Milvus Standalone 向量库连接地址
    @param milvus_collection_name 医学科普与指南知识库向量集合名称
    @param milvus_enabled 是否启用远端 Milvus（为空时自动跟随非 mock 模式）
    @param milvus_timeout_seconds 向量库连接与查询超时秒数
    @param rag_chunk_size 医学文档切片目标字符数
    @param rag_chunk_overlap 医学文档切片重叠字符数
    @param rag_top_k 混合检索压缩召回条数
    @param llm_timeout_seconds 对话模型单次调用超时秒数
    @param asr_provider 语音识别服务模式（mock 或 dashscope_realtime，独立于对话模型配置）
    @param asr_api_key 云端实时语音识别访问密钥
    @param asr_model 云端实时语音识别模型名称
    @param asr_ws_url 云端实时语音识别 WebSocket 地址（留空使用官方默认）
    @param asr_vocabulary_id 云端预设医疗热词表标识（可选）
    @param asr_max_concurrency 单实例并行流式语音识别会话上限
    @param asr_session_max_seconds 单次语音识别会话最大时长秒数
    @param log_level 应用日志输出级别
    @author xiaoqi
    @date 2026-12-04
    """

    model_config = SettingsConfigDict(
        env_file=("../.env", ".env"),
        env_file_encoding="utf-8",
        extra="ignore",
    )

    app_name: str = Field(default="ai-health-service", description="微服务名称")
    app_version: str = Field(default="0.1.0", description="微服务版本号")
    host: str = Field(default="127.0.0.1", description="默认监听地址（仅限本机回环）")
    port: int = Field(default=8000, description="默认监听端口")

    ai_provider: str = Field(
        default="mock",
        description="模型执行模式：mock（离线安全模板）/ openai / rag",
    )
    ai_internal_token: str = Field(
        default="",
        description="Java 业务网关与 AI 服务之间的内部鉴权共享密钥",
    )

    llm_base_url: str = Field(
        default="https://api.deepseek.com/v1",
        description="OpenAI 兼容对话大模型服务地址",
    )
    llm_api_key: str = Field(default="", description="对话大模型访问密钥")
    llm_model: str = Field(default="deepseek-chat", description="对话大模型名称")

    embedding_base_url: str = Field(default="", description="Embedding 向量模型服务地址")
    embedding_api_key: str = Field(default="", description="Embedding 向量模型密钥")
    embedding_model: str = Field(default="text-embedding-v3", description="Embedding 模型名称")
    embedding_dim: int = Field(
        default=1024,
        ge=64,
        le=4096,
        description="稠密向量维度，需与所用 Embedding 模型及向量集合一致",
    )

    milvus_uri: str = Field(
        default="http://127.0.0.1:19530",
        description="Milvus Standalone 向量库连接地址",
    )
    milvus_collection_name: str = Field(
        default="medical_knowledge_chunks",
        description="医学科普与指南知识库向量集合名称",
    )
    milvus_enabled: bool | None = Field(
        default=None,
        description="是否启用远端 Milvus：None 时自动跟随非 mock 模式，true 强制连接，false 强制离线内存检索",
    )
    milvus_timeout_seconds: float = Field(
        default=5.0,
        gt=0,
        description="向量库连接与查询超时秒数",
    )

    rag_chunk_size: int = Field(
        default=420,
        ge=150,
        le=1000,
        description="医学文档切片目标字符数",
    )
    rag_chunk_overlap: int = Field(
        default=50,
        ge=0,
        le=200,
        description="医学文档切片重叠字符数",
    )
    rag_top_k: int = Field(
        default=4,
        ge=1,
        le=10,
        description="混合检索压缩召回条数",
    )
    llm_timeout_seconds: float = Field(
        default=25.0,
        gt=0,
        description="对话模型单次调用超时秒数",
    )

    asr_provider: str = Field(
        default="mock",
        description="语音识别提供模式：mock（离线模拟）/ dashscope_realtime（百炼实时语音识别）",
    )
    asr_api_key: str = Field(default="", description="云端实时语音识别访问密钥（独立于对话模型密钥）")
    asr_model: str = Field(default="fun-asr-realtime", description="云端实时语音识别模型名称")
    asr_ws_url: str = Field(default="", description="云端实时语音识别端点（留空走官方默认端点）")
    asr_vocabulary_id: str = Field(default="", description="云端实时语音识别医疗热词表 ID（可选）")
    asr_max_concurrency: int = Field(
        default=8,
        ge=1,
        le=64,
        description="单实例并行流式语音识别会话上限",
    )
    asr_session_max_seconds: int = Field(
        default=60,
        ge=5,
        le=120,
        description="单次语音识别会话最大时长秒数",
    )

    log_level: str = Field(default="INFO", description="应用日志输出级别")

    @property
    def is_mock_mode(self) -> bool:
        """
        当前是否处于离线 Mock 降级模式

        @return 处于 mock 模式返回 True，否则返回 False
        @author xiaoqi
        @date 2026-12-04
        """
        normalized = self.ai_provider.strip().lower()
        return normalized in {"", "mock"}

    @property
    def use_milvus(self) -> bool:
        """
        是否尝试连接远端 Milvus 向量库

        @return 启用远端 Milvus 返回 True，否则返回 False
        @author xiaoqi
        @date 2026-12-04
        """
        if self.milvus_enabled is not None:
            return self.milvus_enabled
        return not self.is_mock_mode

    @property
    def has_llm_credentials(self) -> bool:
        """
        当前是否具备可用的对话大模型访问凭证

        @return 非 mock 模式且配置有效密钥时返回 True
        @author xiaoqi
        @date 2026-12-04
        """
        return not self.is_mock_mode and bool(self.llm_api_key.strip())

    @property
    def has_embedding_credentials(self) -> bool:
        """
        当前是否具备可用的向量化模型访问凭证

        @return 非 mock 模式且配置有效服务地址与密钥时返回 True
        @author xiaoqi
        @date 2026-12-04
        """
        return (
            not self.is_mock_mode
            and bool(self.embedding_api_key.strip())
            and bool(self.embedding_base_url.strip())
        )

    @property
    def use_mock_asr(self) -> bool:
        """
        当前是否应使用离线模拟语音识别模式（与对话模型解耦，未显式开启云语音且配置密钥时一律走 mock）

        @return 使用模拟模式返回 True，具备云语音配置时返回 False
        @author xiaoqi
        @date 2026-12-07
        """
        normalized = self.asr_provider.strip().lower()
        return normalized in {"", "mock"} or not bool(self.asr_api_key.strip())

    @property
    def effective_asr_ws_url(self) -> str:
        """
        获取生效的云实时语音识别 WebSocket 服务端点

        @return 实时语音识别 WebSocket URL
        @author xiaoqi
        @date 2026-12-07
        """
        custom_url = self.asr_ws_url.strip()
        if custom_url:
            return custom_url
        return "wss://dashscope.aliyuncs.com/api-ws/v1/inference"


@lru_cache
def get_settings() -> Settings:
    """
    获取缓存后的全局配置实例

    @return 全局单例 Settings 对象
    @author xiaoqi
    @date 2026-12-04
    """
    return Settings()
