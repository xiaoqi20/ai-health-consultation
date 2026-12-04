# ai-service

AI 健康问诊与医疗 RAG 独立微服务（`Python 3.13` + `uv` + `FastAPI` + `LangChain` + `LangGraph` + `Milvus`）。

> 当前状态：已完成 Phase 4 工程目录与契约骨架初始化，具体 RAG 检索、切片入库及 LangGraph 五节点推理业务逻辑待按 Phase 4.1 ~ 4.4 逐步填充。

## 本地常用命令

```powershell
# 1. 同步虚拟环境与依赖锁
uv --directory ai-service sync

# 2. 启动本地服务（仅监听 127.0.0.1:8000）
uv --directory ai-service run uvicorn app.main:app --host 127.0.0.1 --port 8000 --reload

# 3. 运行测试套件
uv --directory ai-service run pytest
```
