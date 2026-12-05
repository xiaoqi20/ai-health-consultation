# `ai-service/` 开发规范（Python 3.13 + FastAPI + LangChain + LangGraph + Milvus）

操作 `ai-service/` 目录下任何代码时，必须同时遵守根目录 [../AGENTS.md](../AGENTS.md) 与本规范。

---

## 1. 工程管理与目录规范

- **包管理与环境**：固定使用 **`uv`** 管理虚拟环境与依赖（`pyproject.toml` + `uv.lock`），目标版本 **Python 3.13**；**禁止**混用裸 `pip install` 破坏锁文件。
- **标准目录结构（API 契约 / 图编排 / SDK 服务 / Prompt 四层解耦）**：
  ```text
  ai-service/
  ├── pyproject.toml                       # uv 依赖与工具配置
  ├── uv.lock
  ├── app/
  │   ├── main.py                          # FastAPI 入口、lifespan 客户端生命周期管理、全局异常
  │   ├── core/
  │   │   ├── config.py                    # pydantic-settings 读取环境变量（含 AI_PROVIDER=mock）
  │   │   ├── security.py                  # X-Internal-Token 内部鉴权校验
  │   │   └── logging.py                   # 脱敏结构化日志
  │   ├── api/
  │   │   ├── deps.py                      # FastAPI Depends 注入（Milvus / Graph / 鉴权）
  │   │   └── routers/
  │   │       ├── health.py                # GET  /health
  │   │       ├── consult.py               # POST /internal/ai/consult、/internal/ai/analyze-record
  │   │       └── rag.py                   # POST/DELETE /internal/rag/docs（知识库入库与删索引）
  │   ├── schemas/                         # Pydantic v2 请求/响应/结构化输出模型（consult.py, rag.py）
  │   ├── services/                        # 底层 SDK 封装（图节点只调这里，不直接耦合外部 SDK）
  │   │   ├── milvus_store.py              # langchain-milvus / MilvusClient 混合检索与索引操作
  │   │   ├── embeddings.py                # Embedding 客户端与 mock 降级
  │   │   ├── llm_client.py                # OpenAI 兼容 ChatModel 与 mock 降级
  │   │   └── document_parser.py           # PDF/TXT/MD 解析与医学语义切片
  │   ├── graph/                           # LangGraph 有状态医疗 RAG 引擎
  │   │   ├── state.py                     # JSON 可序列化 TypedDict 状态定义
  │   │   ├── nodes/                       # guardrail.py | rewriter.py | retriever.py | grader.py | generator.py
  │   │   └── workflow.py                  # StateGraph 组装与编译
  │   └── prompts/                         # 独立 Prompt 模板（consult_system.txt, query_rewrite.txt, record_analysis.txt）
  └── tests/                               # pytest 用例（conftest.py、mock 问诊与切片单测）
  ```
- **命名约定**：文件与模块全小写下划线（如 `workflow.py`、`milvus_store.py`）；所有函数必须带完整类型注解（Type Hints）。
- **中文文档与代码注释规范（与 `backend/` Spring Boot 规范保持一致）**：
  - 类与模块顶部统一带中文 Docstring（含功能摘要、`@author xiaoqi`、`@date YYYY-MM-DD`）；
  - 数据承载类（`CamelModel` 子类、`dataclass`、`TypedDict`、`Settings`）须在类 Docstring 中使用 `@param <字段名> <中文业务说明>` 逐项写清全部字段注释；
  - 所有路由函数、依赖注入函数、Service 公开与私有辅助方法、LangGraph 节点及工具函数均需补全中文 Docstring（功能摘要 + `@param`（不含 `self`/`cls`）+ `@return` + `@author` + `@date`）；
  - 模块级与类级常量上方配 `# ...` 中文业务注释，多步骤核心流程使用 `# 1、...`、`# 2、...` 分步中文注释；所有注释仅写业务作用，严禁出现数据库表名与字段名。

### 上下文按需阅读提示（现有核心入口速查索引）
- 应用入口与 `lifespan`：`app/main.py`；依赖容器与注入：`app/api/deps.py`。
- 配置、内部鉴权与日志：`app/core/{config,security,logging}.py`。
- 内部接口契约模型：`app/schemas/{common,consult,rag}.py`。
- 路由入口：`app/api/routers/{health,consult,rag}.py`（`/health`、`/internal/ai/*`、`/internal/rag/docs*`）。
- 底层服务与图引擎：`app/services/{document_parser,embeddings,llm_client,milvus_store,seed_loader}.py`、`app/data/seed_docs/*.md`、`app/graph/{state,workflow}.py`、`app/graph/nodes/*.py`、`app/prompts/{__init__.py,*.txt}`。
- 后续修改单个接口或图节点时，按上表路径直接定位对应文件，不扫描 `.venv/`、`__pycache__/` 或无关节点。

---

## 2. FastAPI + LangChain + LangGraph + Milvus 现代语法铁律

### FastAPI 铁律
- **全链路异步**：所有 I/O 路由一律使用 `async def` 配合 `await graph.ainvoke(...)`，严禁在异步路由中执行同步阻塞 HTTP/向量检索调用。
- **生命周期管理**：必须使用 `lifespan` 上下文管理器在启动时初始化 `MilvusClient`、Embedding 与 LLM 客户端并在退出时关闭；**严禁**使用已废弃的 `@app.on_event("startup")` / `"shutdown"`。
- **强类型约束**：所有路由入参、出参及 LangGraph 节点间外部边界必须使用 **Pydantic v2 `BaseModel`**，严禁传递或返回未定义结构的裸 `dict`。

### LangChain & LangGraph 铁律
- **现代写法**：使用 **LCEL（`|` 管道）** 与 **LangGraph `StateGraph`** 编排有状态流程（查询改写 → Milvus 检索 → 相关性评估 → 结构化生成）。
- **不引入 `deepagents` 封装**：忽略 `langchain-build-agent` Skill 默认推荐的 `deepagents.create_deep_agent`，严格按 `graph/` 目录使用原生 `LangGraph StateGraph` 编排确定性医疗 RAG 流水线。
- **禁止废弃 API**：**严禁**生成 legacy `LLMChain`、`ConversationChain` 或旧版 `AgentExecutor`。
- **State 可序列化**：`StateGraph` 的 `TypedDict` / `BaseModel` 状态必须保持纯 JSON 可序列化；只传本次对话必要上下文，不把全量历史病历塞入持久化图状态。

### Milvus 铁律（极其关键）
- **现代客户端接口**：一律使用 **`langchain-milvus`** 或新版 **`pymilvus.MilvusClient`** + **`DataType` 枚举**（如 `DataType.FLOAT_VECTOR`、`DataType.VARCHAR`）。
- **禁止旧版 ORM API**：**严禁**使用 `connections.connect()`、`Collection(...)`、`utility.list_collections()` 等旧版全局连接 ORM 写法，避免异步并发与连接池冲突。
- **Schema 规划**：Collection Schema 在创建后不可随意变更，建表前先定义好 `id`、`doc_id`、`title`、`category`、`section`、`updated_at` 与向量字段。

---

## 3. 医疗 RAG 与安全护栏规范

- **医学文档切片**：使用 `RecursiveCharacterTextSplitter` 按医学段落与中文标点切分（推荐 `chunk_size=300~500`，`chunk_overlap=50`），保留剂量、禁忌与适应症完整性；每条 Chunk 必须写入 `doc_id`、`title`、`category`、`section`、`updated_at` 元数据，支持管理端按 `doc_id` 精准删除重建索引。
- **混合检索（Hybrid Search）**：医疗术语与药名对关键词敏感，优先采用 **Milvus 混合检索（Dense 语义向量 + BM25 稀疏检索 + RRF 融合）**，召回后压缩至 Top 3~5 高相关片段再送入 LLM。
- **结构化输出与医疗边界**：强制大模型输出 Pydantic 结构化字段（`summary`、`possible_directions`、`suggestions`、`citations`、`seek_care_urgently`、`disclaimer`）。System Prompt 必须约束：
  1. 严格基于检索到的医学参考资料回答；资料不足时明确提示“暂无充分依据，请咨询专业医师”，严禁编造医学结论或虚构临床概率。
  2. 所有输出固定定位为“健康参考信息”，不构成临床诊断或处方；识别急危重症关键词时直接触发高危提示并引导线下就医。
- **离线 Mock 降级**：必须保留 `AI_PROVIDER=mock` 分支，在无外部 LLM/Embedding Key 或未启动 Milvus 的纯本地环境下，仍能返回符合同款 Pydantic Schema 的模拟结构化结果供前后端联调。

---

## 4. Skill 协同与冲突覆盖

- **适用 Skills**：本端协同参考 `fastapi-templates`、`langchain-build-agent`、`milvus`。
- **冲突覆盖（本文件优先）**：
  - 仅借鉴 `fastapi-templates` 的异步路由、`Depends` 注入与 `pytest` + `httpx` 测试结构，**严禁引入**其中的 SQLAlchemy/ORM、`models/`、PostgreSQL/MongoDB 或用户 JWT 登录模板（业务库与用户鉴权均在 Java `backend/`）。
  - **依赖管理**：忽略 `milvus` 等 Skill 中的 `pip install` 提示，统一使用 `uv`（`pyproject.toml` + `uv.lock`）。

---

## 5. 服务安全边界与验证命令

- **内部访问隔离**：服务默认仅监听 `127.0.0.1:8000`；除 `/health` 外的所有路由必须强制校验请求头 `X-Internal-Token == settings.ai_internal_token`。
- **隐私脱敏**：日志禁止打印用户真实姓名、手机号、完整病历原文或 API Key。
- **验证命令**：改动后执行 `uv --directory ai-service run pytest`（至少保证 mock 链路、Schema 校验与健康检查全部通过）。
