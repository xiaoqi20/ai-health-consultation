# ai-service

AI 健康问诊与医疗 RAG 独立微服务（`Python 3.13` + `uv` + `FastAPI` + `LangChain` + `LangGraph` + `Milvus`）。

> 当前状态：已完成 Phase 4.1 ~ 4.4 全量实现，支持 `AI_PROVIDER=mock` 离线同构安全推理与真实 Milvus + OpenAI 兼容大模型 RAG 一键切换。
>
> 代码导读（图解版）：[docs/code-tour.md](docs/code-tour.md)

## 本地常用命令

```powershell
# 1. 同步虚拟环境与依赖锁
uv --directory ai-service sync

# 2. 启动本地服务（仅监听 127.0.0.1:8000）
uv --directory ai-service run uvicorn app.main:app --host 127.0.0.1 --port 8000 --reload

# 3. 运行自动化测试套件
uv --directory ai-service run pytest -v

# 4. 启动本地 Milvus Standalone 后一键灌入初始医学科普种子文档
docker compose --profile ai up -d
uv --directory ai-service run python -m app.services.seed_loader
```

## 模式切换说明

- **离线联调模式（默认）**：`AI_PROVIDER=mock`，无需外部大模型 Key 或 Milvus 容器，启动时自动加载 5 篇初始医学科普种子文档至内存混合检索引擎（Dense + BM25 + RRF），完整走通 LangGraph 五节点流水线并返回知识库引用溯源。
- **在线 RAG 模式**：在根目录 `.env` 中设置 `AI_PROVIDER=rag`、`AI_INTERNAL_TOKEN`、`LLM_BASE_URL` / `LLM_API_KEY` / `LLM_MODEL`、`EMBEDDING_BASE_URL` / `EMBEDDING_API_KEY` 与 `MILVUS_URI=http://127.0.0.1:19530`，并启动 `docker compose --profile ai up -d`。
