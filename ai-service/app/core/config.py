"""应用环境变量与运行时配置底座。"""

from functools import lru_cache

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """全局运行配置，统一从环境变量及根目录或本目录 .env 文件读取。"""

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

    milvus_uri: str = Field(
        default="http://127.0.0.1:19530",
        description="Milvus Standalone 向量库连接地址",
    )
    milvus_collection_name: str = Field(
        default="medical_knowledge_chunks",
        description="医学科普与指南知识库向量集合名称",
    )

    log_level: str = Field(default="INFO", description="应用日志输出级别")

    @property
    def is_mock_mode(self) -> bool:
        """当前是否处于离线 Mock 降级模式。"""
        normalized = self.ai_provider.strip().lower()
        return normalized in {"", "mock"}


@lru_cache
def get_settings() -> Settings:
    """获取缓存后的全局配置实例。"""
    return Settings()
