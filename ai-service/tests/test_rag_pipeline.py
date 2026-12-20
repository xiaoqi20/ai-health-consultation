"""
医学文档切片、Milvus 混合检索与 RAG 入库删索引全流程测试

@author xiaoqi
@date 2026-12-04
"""

from pathlib import Path
from typing import Any

from httpx import AsyncClient
import pytest

from app.core.config import Settings
from app.core.security import INTERNAL_TOKEN_HEADER
from app.graph.nodes.grader import grader_node, make_grader_node
from app.schemas.rag import RagDocIndexRequest
from app.services.document_parser import DocumentParser, ParsedChunk
from app.services.embeddings import EmbeddingService
from app.services.milvus_store import MilvusStore
from tests.conftest import TEST_INTERNAL_TOKEN


def _build_minimal_text_pdf(target_path: Path, ascii_text: str) -> None:
    """
    构造包含可提取英文文本流的标准最小 PDF 文件，用于测试 PDF 解析链路

    @param target_path 输出 PDF 文件路径
    @param ascii_text 写入正文流的可打印 ASCII 文本
    @return None
    @author xiaoqi
    @date 2026-12-04
    """
    stream = f"BT\n/F1 12 Tf\n72 720 Td\n({ascii_text}) Tj\nET\n".encode("latin1")
    objects = [
        b"1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n",
        b"2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n",
        (
            b"3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] "
            b"/Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>\nendobj\n"
        ),
        b"4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n",
        f"5 0 obj\n<< /Length {len(stream)} >>\nstream\n".encode("latin1")
        + stream
        + b"endstream\nendobj\n",
    ]
    parts = [b"%PDF-1.4\n"]
    offsets = [0]
    for obj in objects:
        offsets.append(sum(len(p) for p in parts))
        parts.append(obj)
    xref_pos = sum(len(p) for p in parts)
    xref_lines = [f"xref\n0 {len(objects) + 1}\n0000000000 65535 f \n".encode("latin1")]
    for off in offsets[1:]:
        xref_lines.append(f"{off:010d} 00000 n \n".encode("latin1"))
    trailer = (
        f"trailer\n<< /Size {len(objects) + 1} /Root 1 0 R >>\n"
        f"startxref\n{xref_pos}\n%%EOF\n"
    ).encode("latin1")
    target_path.write_bytes(b"".join(parts + xref_lines + [trailer]))


def test_document_parser_preserves_medical_sections_and_metadata(tmp_path: Path) -> None:
    """
    校验 Markdown / TXT / PDF 切片均包含完整元数据且按中文标点分段

    @param tmp_path pytest 临时目录夹具
    @return None
    @author xiaoqi
    @date 2026-12-04
    """
    md_text = (
        "# 支气管哮喘日常管理\n\n"
        "【注意事项】\n"
        "外出建议随身携带应急吸入装置，避免接触花粉、尘螨与冷空气刺激。"
        "若夜间频繁憋醒或活动后气促加重，应尽快前往呼吸内科复查评估。\n"
    )
    req_md = RagDocIndexRequest(
        doc_id=301,
        title="哮喘居家管理指南",
        category="呼吸",
        file_ext="md",
        raw_text=md_text,
        updated_at="2026-12-04 10:00:00",
    )
    parser = DocumentParser(chunk_size=160, chunk_overlap=20)
    md_chunks = parser.parse_and_split(req_md)
    assert len(md_chunks) >= 1
    assert md_chunks[0].doc_id == 301
    assert md_chunks[0].title == "哮喘居家管理指南"
    assert md_chunks[0].category == "呼吸"
    assert md_chunks[0].section == "注意事项"
    assert md_chunks[0].updated_at == "2026-12-04 10:00:00"

    txt_file = tmp_path / "sleep_care.txt"
    txt_file.write_text("保持规律作息，睡前两小时避免浓茶或咖啡饮用。", encoding="utf-8")
    req_txt = RagDocIndexRequest(
        doc_id=302,
        title="失眠生活方式指导",
        category="科普",
        file_ext="txt",
        file_path=str(txt_file),
    )
    txt_chunks = parser.parse_and_split(req_txt)
    assert len(txt_chunks) == 1
    assert "规律作息" in txt_chunks[0].content

    pdf_file = tmp_path / "sample.pdf"
    _build_minimal_text_pdf(pdf_file, "Home blood pressure monitoring guide")
    req_pdf = RagDocIndexRequest(
        doc_id=303,
        title="英文血压指南摘要",
        category="慢病",
        file_ext="pdf",
        file_path=str(pdf_file),
    )
    pdf_chunks = parser.parse_and_split(req_pdf)
    assert len(pdf_chunks) == 1
    assert pdf_chunks[0].section == "第 1 页"
    assert "blood pressure" in pdf_chunks[0].content


async def test_rag_routes_index_reindex_validate_and_delete(client: AsyncClient) -> None:
    """
    测试 RAG 文档入库校验、重建幂等、混合检索命中与按 ID 精准删除

    @param client 异步 HTTP 测试客户端
    @return None
    @author xiaoqi
    @date 2026-12-04
    """
    headers = {INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN}

    # 1、既不传 rawText 也不传 filePath 应返回 422
    invalid_resp = await client.post(
        "/internal/rag/docs",
        json={
            "docId": 9001,
            "title": "空来源测试",
            "category": "科普",
            "fileExt": "md",
        },
        headers=headers,
    )
    assert invalid_resp.status_code == 422

    # 2、不存在的本地文件应安全返回 FAILED 状态
    missing_file_resp = await client.post(
        "/internal/rag/docs",
        json={
            "docId": 9002,
            "title": "不存在的文件",
            "category": "科普",
            "fileExt": "txt",
            "filePath": "C:/nonexistent/not_found_12345.txt",
        },
        headers=headers,
    )
    assert missing_file_resp.status_code == 200
    assert missing_file_resp.json()["indexStatus"] == "FAILED"

    # 3、首次入库与同 docId 重建索引
    first_resp = await client.post(
        "/internal/rag/docs",
        json={
            "docId": 9003,
            "title": "痛风与高尿酸饮食参考",
            "category": "慢病",
            "source": "营养健康科普",
            "version": "v1.0",
            "fileExt": "md",
            "rawText": "## 低嘌呤饮食\n痛风人群日常建议减少动物内脏与浓肉汤摄入，每日注意充足饮水。",
        },
        headers=headers,
    )
    assert first_resp.status_code == 200
    first_body = first_resp.json()
    assert first_body["indexStatus"] == "INDEXED"
    assert first_body["chunkCount"] >= 1

    reindex_resp = await client.post(
        "/internal/rag/docs",
        json={
            "docId": 9003,
            "title": "痛风与高尿酸饮食参考",
            "category": "慢病",
            "source": "营养健康科普",
            "version": "v1.1",
            "fileExt": "md",
            "rawText": "## 低嘌呤饮水\n建议每日饮水 2000 毫升以上并限制酒精饮品，规律复查血尿酸。",
        },
        headers=headers,
    )
    assert reindex_resp.status_code == 200
    assert reindex_resp.json()["indexStatus"] == "INDEXED"

    # 4、问诊在请求结合资料分析时应能命中新入库的 9003 文档并在 references 中溯源
    consult_resp = await client.post(
        "/internal/ai/consult",
        json={
            "userId": 1001,
            "sessionType": "GENERAL_QA",
            "question": "痛风人群平时血尿酸高在饮水和饮食上需要注意什么，请帮我综合分析一下？",
        },
        headers=headers,
    )
    assert consult_resp.status_code == 200
    assert consult_resp.json()["replyType"] == "ANALYSIS"
    refs = consult_resp.json()["summaryCard"]["references"]
    assert any(ref["sourceType"] == "KNOWLEDGE" and ref["sourceId"] == 9003 for ref in refs)

    # 5、删除索引后再次删除返回 0 且不再被检索命中
    del_resp = await client.delete("/internal/rag/docs/9003", headers=headers)
    assert del_resp.status_code == 200
    assert del_resp.json()["deletedCount"] == reindex_resp.json()["chunkCount"]
    assert del_resp.json()["status"] == "DELETED"

    del_again = await client.delete("/internal/rag/docs/9003", headers=headers)
    assert del_again.status_code == 200
    assert del_again.json()["deletedCount"] == 0


async def test_hybrid_search_ranks_relevant_medical_chunk_first() -> None:
    """
    校验稠密向量 + BM25 + RRF 混合检索能够将最匹配的医学切片排在首位

    @return None
    @author xiaoqi
    @date 2026-12-04
    """
    settings = Settings(ai_provider="mock", milvus_enabled=False, ai_internal_token=TEST_INTERNAL_TOKEN)
    embeddings = EmbeddingService(settings)
    store = MilvusStore(settings)
    parser = DocumentParser()

    await store.initialize()
    await embeddings.initialize()

    docs = [
        RagDocIndexRequest(
            doc_id=501,
            title="高血压监测",
            category="慢病",
            file_ext="md",
            raw_text="测量血压前需静坐休息 5 分钟，记录收缩压和舒张压。",
        ),
        RagDocIndexRequest(
            doc_id=502,
            title="胃食管反流饮食",
            category="内科",
            file_ext="md",
            raw_text="反酸烧心人群睡前 3 小时不宜进食，避免辛辣油腻与高脂饮食。",
        ),
    ]
    for doc in docs:
        chunks = parser.parse_and_split(doc)
        vectors = await embeddings.embed_documents([c.content for c in chunks])
        await store.upsert_chunks(chunks, vectors)

    q_vec = await embeddings.embed_query("经常反酸烧心睡前饮食注意什么")
    hits = await store.hybrid_search("经常反酸烧心睡前饮食注意什么", q_vec, top_k=2)
    assert len(hits) == 2
    assert hits[0].doc_id == 502

    await embeddings.close()
    await store.close()


async def test_milvus_store_passes_token_to_async_client(monkeypatch: pytest.MonkeyPatch) -> None:
    """
    校验初始化远端 Milvus/Zilliz Cloud 客户端时正确透传去除空白后的 token 参数

    @param monkeypatch pytest 替换夹具
    @return None
    @author xiaoqi
    @date 2026-12-15
    """
    captured_kwargs: dict[str, Any] = {}

    class FakeAsyncMilvusClient:
        """捕获构造参数的轻量模拟异步客户端"""

        def __init__(self, **kwargs: Any) -> None:
            captured_kwargs.update(kwargs)

        async def has_collection(self, collection_name: str) -> bool:
            assert collection_name == "medical_knowledge_chunks"
            return True

        async def close(self) -> None:
            return None

    monkeypatch.setattr("app.services.milvus_store.AsyncMilvusClient", FakeAsyncMilvusClient)

    settings = Settings(
        ai_provider="openai",
        milvus_enabled=True,
        milvus_uri="https://example.zillizcloud.com",
        milvus_token="  demo-token  ",
        milvus_timeout_seconds=20.0,
    )
    store = MilvusStore(settings)
    await store.initialize()

    assert store.backend_mode == "milvus"
    assert captured_kwargs == {
        "uri": "https://example.zillizcloud.com",
        "token": "demo-token",
        "timeout": 20.0,
    }

    await store.close()


async def test_grader_retains_primary_doc_companions_and_rejects_no_evidence() -> None:
    """
    校验相关性筛选节点保留主文档伴随章节切片并保持原始顺序，同时准确拒答无依据问题

    @return None
    @author xiaoqi
    @date 2026-12-17
    """
    # 1、主文档中即使某些关键护理/急救切片字面重合低甚至为 0，也应随主文档一并按原序保留
    diarrhea_chunks = [
        {
            "chunk_id": "19_0",
            "doc_id": 19,
            "title": "急性腹泻：补液、饮食与就医指征",
            "category": "内科",
            "section": "急性腹泻的常见原因",
            "content": "每日排便3次及以上，大便呈水样，容易因脱水出现电解质紊乱。",
            "score": 0.032,
        },
        {
            "chunk_id": "19_1",
            "doc_id": 19,
            "title": "急性腹泻：补液、饮食与就医指征",
            "category": "内科",
            "section": "居家护理：补液和饮食是关键",
            "content": "首选口服补液盐III，按说明书冲配少量多次服用，避免果汁或碳酸饮料。",
            "score": 0.031,
        },
        {
            "chunk_id": "19_2",
            "doc_id": 19,
            "title": "急性腹泻：补液、饮食与就医指征",
            "category": "内科",
            "section": "等待急救时的正确做法",
            "content": "若出现意识模糊或无法进水，请及时联系急诊人员并注意平卧观察。",
            "score": 0.030,
        },
        {
            "chunk_id": "19_3",
            "doc_id": 19,
            "title": "急性腹泻：补液、饮食与就医指征",
            "category": "内科",
            "section": "需要尽快就医的信号",
            "content": "伴高热、血便、尿量明显减少或长时间无尿时应立即就诊。",
            "score": 0.029,
        },
    ]
    kept_res = await grader_node(
        {
            "question": "拉肚子两天水样便，口干尿少怎么补液？",
            "rewritten_query": "拉肚子两天水样便，口干尿少怎么补液？",
            "retrieved_chunks": diarrhea_chunks,
        }
    )
    assert kept_res["evidence_sufficient"] is True
    assert [item["chunk_id"] for item in kept_res["retrieved_chunks"]] == [
        "19_0",
        "19_1",
        "19_2",
        "19_3",
    ]

    # 2、无依据问题即使候选中混入同年份或泛化词“基本原则”，也应判定证据不足
    no_evidence_cases = [
        (
            "2026年诺贝尔医学奖颁给了谁？",
            [
                {
                    "chunk_id": "17_4",
                    "doc_id": 17,
                    "title": "孕期与哺乳期常见用药安全",
                    "category": "用药安全",
                    "section": "常见误区",
                    "content": "来源：健康科普（2026-10-17），请咨询专业医师。",
                    "score": 0.029,
                }
            ],
        ),
        (
            "量子纠缠的基本原理是什么？",
            [
                {
                    "chunk_id": "9_0",
                    "doc_id": 9,
                    "title": "儿童常见用药安全与误区：儿童不是“成人减半”",
                    "category": "用药安全",
                    "section": "儿童用药的基本原则",
                    "content": "儿童用药的基本原则是严格按体重和医嘱核对剂量。",
                    "score": 0.028,
                }
            ],
        ),
    ]
    for question, candidates in no_evidence_cases:
        res = await grader_node(
            {
                "question": question,
                "rewritten_query": question,
                "retrieved_chunks": candidates,
            }
        )
        assert res["evidence_sufficient"] is False
        assert res["retrieved_chunks"] == []


async def test_grader_expands_missing_primary_doc_siblings_from_store() -> None:
    """
    校验主文档仅部分切片进入初始候选时自动补全同源章节，且无依据问题不触发任何补全

    @return None
    @author xiaoqi
    @date 2026-12-17
    """
    settings = Settings(ai_provider="mock", milvus_enabled=False, ai_internal_token=TEST_INTERNAL_TOKEN)
    store = MilvusStore(settings)
    await store.initialize()

    # 1、构造 5 条切片的同源知识文档写入内存存储（特意覆盖第 4 篇“等待急救时的正确做法”）
    sections = [
        ("呕血、黑便提示什么", "柏油样黑便常提示上消化道出血。"),
        ("需要区分的情况", "动物血或铁剂可能导致大便发黑。"),
        ("出现这些情况，立即拨打 120 或急诊", "伴头晕心慌或冷汗时应立即拨打120。"),
        ("等待急救时的正确做法", "等待救护车期间平卧休息，呕吐时将头偏向一侧。"),
        ("常见误区", "不要自行服用止痛药或驾车前往医院。"),
    ]
    chunks = [
        ParsedChunk(
            chunk_id=f"66_{idx}",
            doc_id=66,
            title="呕血与黑便：消化道出血的识别与急救",
            category="急诊提示",
            section=sec,
            updated_at="2026-12-17",
            content=content,
        )
        for idx, (sec, content) in enumerate(sections)
    ]
    await store.upsert_chunks(chunks, [[0.1] * 8 for _ in chunks])

    grade_node = make_grader_node(milvus_store=store)

    # 2、仅传入 2 条初始候选时，应自动补全同文档剩余 3 条切片并包含“等待急救时的正确做法”
    initial_candidates = [
        {
            "chunk_id": "66_0",
            "doc_id": 66,
            "title": "呕血与黑便：消化道出血的识别与急救",
            "category": "急诊提示",
            "section": "呕血、黑便提示什么",
            "content": "柏油样黑便常提示上消化道出血。",
            "score": 0.032,
        },
        {
            "chunk_id": "66_2",
            "doc_id": 66,
            "title": "呕血与黑便：消化道出血的识别与急救",
            "category": "急诊提示",
            "section": "出现这些情况，立即拨打 120 或急诊",
            "content": "伴头晕心慌或冷汗时应立即拨打120。",
            "score": 0.031,
        },
    ]
    expanded = await grade_node(
        {
            "question": "大便发黑像柏油，还头晕心慌怎么回事？",
            "rewritten_query": "大便发黑像柏油，还头晕心慌怎么回事？",
            "retrieved_chunks": initial_candidates,
        }
    )
    assert expanded["evidence_sufficient"] is True
    kept = expanded["retrieved_chunks"]
    assert len(kept) == 5
    assert [item["chunk_id"] for item in kept[:2]] == ["66_0", "66_2"]
    assert any(item["section"] == "等待急救时的正确做法" for item in kept)

    # 3、无依据问题即使存在同存储文档，也不得触发同源补全
    unrelated = await grade_node(
        {
            "question": "今天广州的天气怎么样？",
            "rewritten_query": "今天广州的天气怎么样？",
            "retrieved_chunks": [
                {
                    "chunk_id": "66_0",
                    "doc_id": 66,
                    "title": "呕血与黑便：消化道出血的识别与急救",
                    "category": "急诊提示",
                    "section": "呕血、黑便提示什么",
                    "content": "柏油样黑便常提示上消化道出血。",
                    "score": 0.032,
                }
            ],
        }
    )
    assert unrelated["evidence_sufficient"] is False
    assert unrelated["retrieved_chunks"] == []

    await store.close()


async def test_grader_uses_reranker_and_falls_back_on_error() -> None:
    """
    校验相关性评估节点优先使用语义重排捞回同义片段并过滤噪声，异常或返回空时平滑回退 bigram 规则

    @return None
    @author xiaoqi
    @date 2026-12-20
    """
    from app.services.reranker import RerankResult

    class _FakeReranker:
        """可控行为的模拟语义重排服务"""

        is_ready = True

        def __init__(self, mode: str) -> None:
            self._mode = mode

        async def rerank(
            self,
            query: str,
            documents: list[str],
            top_n: int | None = None,
        ) -> list[RerankResult] | None:
            _ = (query, documents, top_n)
            if self._mode == "raise":
                raise RuntimeError("rerank endpoint timeout")
            if self._mode == "none":
                return None
            # 第 0 条字面零重合但语义高相关，第 1 条噪声低分
            return [
                RerankResult(index=0, score=0.86),
                RerankResult(index=1, score=0.12),
            ]

    candidates = [
        {
            "chunk_id": "88_0",
            "doc_id": 88,
            "title": "心肌梗死早期识别与规范管理",
            "category": "心血管",
            "section": "早期识别",
            "content": "冠状动脉急性阻塞常表现为持续性压榨样不适。",
            "score": 0.02,
        },
        {
            "chunk_id": "99_0",
            "doc_id": 99,
            "title": "普通感冒护理",
            "category": "呼吸",
            "section": "休息与饮水",
            "content": "感冒期间建议清淡饮食、适当饮水并保证睡眠。",
            "score": 0.01,
        },
    ]
    state = {
        "question": "怎么预防心梗？",
        "rewritten_query": "怎么预防心梗？",
        "retrieved_chunks": candidates,
    }

    # 1、语义重排就绪时：捞回字面零重合的同义文档并剔除低分噪声，且附带 rerank_score
    reranked_res = await make_grader_node(
        reranker=_FakeReranker("ok"),  # type: ignore[arg-type]
        settings=Settings(rerank_score_threshold=0.35),
    )(state)
    assert reranked_res["evidence_sufficient"] is True
    assert [item["chunk_id"] for item in reranked_res["retrieved_chunks"]] == ["88_0"]
    assert reranked_res["retrieved_chunks"][0]["rerank_score"] == 0.86

    # 2、重排抛异常或返回 None 时：无缝回退 bigram 规则（此处无字面重合，判定证据不足）
    for fallback_mode in ("raise", "none"):
        fallback_res = await make_grader_node(
            reranker=_FakeReranker(fallback_mode),  # type: ignore[arg-type]
            settings=Settings(rerank_score_threshold=0.35),
        )(state)
        assert fallback_res["evidence_sufficient"] is False
        assert fallback_res["retrieved_chunks"] == []


async def test_workflow_crag_single_retry_expands_colloquial_query() -> None:
    """
    校验完整状态图在证据不足时仅触发一次 CRAG 扩展重检，口语词扩写后可命中且绝不死循环

    @return None
    @author xiaoqi
    @date 2026-12-20
    """
    from app.graph.workflow import build_consult_graph
    from app.services.milvus_store import RetrievedChunk

    class _FakeEmbeddings:
        """返回固定占位向量的轻量模拟编码服务"""

        async def embed_query(self, text: str) -> list[float]:
            _ = text
            return [0.1, 0.2, 0.3]

    class _SpyStore:
        """记录检索查询与次数的模拟混合检索存储"""

        def __init__(self, hit_on_expanded: bool) -> None:
            self.queries: list[str] = []
            self._hit_on_expanded = hit_on_expanded

        async def hybrid_search(
            self,
            query_text: str,
            query_vector: list[float],
            top_k: int = 5,
        ) -> list[RetrievedChunk]:
            _ = (query_vector, top_k)
            self.queries.append(query_text)
            if self._hit_on_expanded and "糖化血红蛋白" in query_text:
                return [
                    RetrievedChunk(
                        chunk_id="77_0",
                        doc_id=77,
                        title="糖尿病与糖化血红蛋白监测指南",
                        category="内分泌",
                        section="检测频率",
                        content="糖化血红蛋白反映近 2 至 3 个月平均血糖水平。",
                        score=0.04,
                    )
                ]
            return []

        async def get_chunks_by_doc_id(self, doc_id: int, limit: int = 8) -> list[RetrievedChunk]:
            _ = (doc_id, limit)
            return []

    base_state = {
        "user_id": 3001,
        "session_type": "GENERAL_QA",
        "endpoint_mode": "consult",
        "question": "糖化偏高日常要注意什么？",
        "history": [],
        "profile_summary": None,
        "library_docs": [],
        "uploaded_files": [],
    }

    # 1、首轮未命中 -> 回流 rewriter 扩展出“糖化血红蛋白 血糖管理” -> 二轮命中
    hit_store = _SpyStore(hit_on_expanded=True)
    hit_graph = build_consult_graph(
        milvus_store=hit_store,  # type: ignore[arg-type]
        embedding_service=_FakeEmbeddings(),  # type: ignore[arg-type]
    )
    hit_state = await hit_graph.ainvoke(base_state)
    assert len(hit_store.queries) == 2
    assert "糖化血红蛋白" in hit_store.queries[1]
    assert hit_state["retrieval_attempts"] == 2
    assert hit_state["evidence_sufficient"] is True

    # 2、两轮均无命中时严格受限于最多 2 次检索，不得陷入循环
    miss_store = _SpyStore(hit_on_expanded=False)
    miss_graph = build_consult_graph(
        milvus_store=miss_store,  # type: ignore[arg-type]
        embedding_service=_FakeEmbeddings(),  # type: ignore[arg-type]
    )
    miss_state = await miss_graph.ainvoke(base_state)
    assert len(miss_store.queries) == 2
    assert miss_state["retrieval_attempts"] == 2
    assert miss_state["evidence_sufficient"] is False


async def test_agentic_crag_decompose_parallel_retrieval_and_trace() -> None:
    """
    校验在线反思判定 decompose 时并行执行双子查询、RRF 融合两篇文档并输出追踪字段

    @return None
    @author xiaoqi
    @date 2026-12-20
    """
    from app.graph.nodes.crag_reflector import CragReflectionDecision
    from app.graph.nodes.generator import LlmConsultOutput
    from app.graph.trace import build_rag_trace
    from app.graph.workflow import build_consult_graph
    from app.services.milvus_store import RetrievedChunk

    class _FakeEmbeddings:
        async def embed_query(self, text: str) -> list[float]:
            _ = text
            return [0.1, 0.2, 0.3]

    class _DecomposeStore:
        def __init__(self) -> None:
            self.queries: list[str] = []

        async def hybrid_search(
            self,
            query_text: str,
            query_vector: list[float],
            top_k: int = 5,
        ) -> list[RetrievedChunk]:
            _ = (query_vector, top_k)
            self.queries.append(query_text)
            if query_text == "糖尿病 饮食控制":
                return [
                    RetrievedChunk(
                        chunk_id="d1_0",
                        doc_id=101,
                        title="糖尿病饮食控制指南",
                        category="内分泌",
                        section="主食替换",
                        content="糖尿病患者可适当用全谷物替代部分精制主食。",
                        score=0.05,
                    )
                ]
            if query_text == "高血压 低钠限盐":
                return [
                    RetrievedChunk(
                        chunk_id="d2_0",
                        doc_id=102,
                        title="高血压低钠限盐科普",
                        category="心血管",
                        section="钠摄入",
                        content="高血压患者每日食盐摄入建议不超过 5 克。",
                        score=0.04,
                    )
                ]
            return []

        async def get_chunks_by_doc_id(self, doc_id: int, limit: int = 8) -> list[RetrievedChunk]:
            _ = (doc_id, limit)
            return []

    class _DecomposeLlm:
        is_ready = True

        async def generate_structured(self, system_prompt: str, user_prompt: str, output_schema):
            _ = (system_prompt, user_prompt)
            if output_schema is CragReflectionDecision:
                return CragReflectionDecision(
                    thought="问题同时涉及糖尿病饮食与高血压控盐，需拆解并行检索",
                    action="decompose",
                    queries=["糖尿病 饮食控制", "高血压 低钠限盐"],
                )
            return LlmConsultOutput(
                reply_type="TEXT",
                answer_text="建议同时关注主食升糖控制与每日限盐管理。",
                focus_points=[],
                next_step_actions=[],
                visit_advice="",
            )

    store = _DecomposeStore()
    graph = build_consult_graph(
        milvus_store=store,  # type: ignore[arg-type]
        embedding_service=_FakeEmbeddings(),  # type: ignore[arg-type]
        llm_client=_DecomposeLlm(),  # type: ignore[arg-type]
    )
    final_state = await graph.ainvoke(
        {
            "user_id": 3002,
            "session_type": "GENERAL_QA",
            "endpoint_mode": "consult",
            "question": "血糖高又血压高日常怎么吃饭？",
            "history": [],
            "profile_summary": None,
            "library_docs": [],
            "uploaded_files": [],
        }
    )
    assert final_state["retrieval_attempts"] == 2
    assert final_state["crag_action"] == "decompose"
    assert final_state["evidence_sufficient"] is True
    assert len(store.queries) == 3
    doc_ids = {int(item["doc_id"]) for item in final_state["retrieved_chunks"]}
    assert {101, 102}.issubset(doc_ids)

    trace = build_rag_trace(final_state)
    assert trace["retrievalAttempts"] == 2
    assert trace["cragAction"] == "decompose"
    assert trace["cragSubQueriesCount"] == 2
    assert trace["cragThought"]


async def test_agentic_crag_clarify_short_circuits_second_retrieval() -> None:
    """
    校验在线反思判定 clarify 时跳过二次盲搜，并在模板兜底路径产出 CLARIFICATION 追问

    @return None
    @author xiaoqi
    @date 2026-12-20
    """
    from app.graph.nodes.crag_reflector import CragReflectionDecision
    from app.graph.nodes.generator import LlmConsultOutput
    from app.graph.nodes.generator_templates import build_template_response
    from app.graph.workflow import build_consult_graph
    from app.services.milvus_store import RetrievedChunk

    class _FakeEmbeddings:
        async def embed_query(self, text: str) -> list[float]:
            _ = text
            return [0.1, 0.2, 0.3]

    class _EmptyStore:
        def __init__(self) -> None:
            self.queries: list[str] = []

        async def hybrid_search(
            self,
            query_text: str,
            query_vector: list[float],
            top_k: int = 5,
        ) -> list[RetrievedChunk]:
            _ = (query_vector, top_k)
            self.queries.append(query_text)
            return []

        async def get_chunks_by_doc_id(self, doc_id: int, limit: int = 8) -> list[RetrievedChunk]:
            _ = (doc_id, limit)
            return []

    class _ClarifyLlm:
        is_ready = True

        async def generate_structured(self, system_prompt: str, user_prompt: str, output_schema):
            _ = (system_prompt, user_prompt)
            if output_schema is CragReflectionDecision:
                return CragReflectionDecision(
                    thought="缺少持续时间与伴随症状",
                    action="clarify",
                    queries=[],
                    clarify_hint="需补充头晕持续时间与伴随症状",
                )
            return LlmConsultOutput(
                reply_type="CLARIFICATION",
                answer_text="请问您头晕持续多久了？是否伴随恶心或视物旋转？",
                focus_points=[],
                next_step_actions=[],
                visit_advice="",
            )

    store = _EmptyStore()
    graph = build_consult_graph(
        milvus_store=store,  # type: ignore[arg-type]
        embedding_service=_FakeEmbeddings(),  # type: ignore[arg-type]
        llm_client=_ClarifyLlm(),  # type: ignore[arg-type]
    )
    final_state = await graph.ainvoke(
        {
            "user_id": 3003,
            "session_type": "GENERAL_QA",
            "endpoint_mode": "consult",
            "question": "我最近总有点头晕",
            "history": [],
            "profile_summary": None,
            "library_docs": [],
            "uploaded_files": [],
        }
    )
    assert len(store.queries) == 1
    assert final_state["retrieval_attempts"] == 1
    assert final_state["crag_action"] == "clarify"
    assert "持续时间" in final_state["crag_clarify_hint"]

    tpl = build_template_response(final_state, [], "fallback", False)
    assert tpl["reply_type"] == "CLARIFICATION"
    assert "持续时间" in tpl["answer_text"]


async def test_agentic_crag_offline_compound_split_and_llm_failure_fallback() -> None:
    """
    校验离线复合问题自动拆解检索，以及反思 LLM 异常/返回错类型时安全降级且不死循环

    @return None
    @author xiaoqi
    @date 2026-12-20
    """
    from app.graph.workflow import build_consult_graph
    from app.services.milvus_store import RetrievedChunk

    class _FakeEmbeddings:
        async def embed_query(self, text: str) -> list[float]:
            _ = text
            return [0.1, 0.2, 0.3]

    class _CompoundStore:
        def __init__(self, hit_split: bool) -> None:
            self.queries: list[str] = []
            self._hit_split = hit_split

        async def hybrid_search(
            self,
            query_text: str,
            query_vector: list[float],
            top_k: int = 5,
        ) -> list[RetrievedChunk]:
            _ = (query_vector, top_k)
            self.queries.append(query_text)
            if not self._hit_split:
                return []
            if "血糖" in query_text and "发热" not in query_text:
                return [
                    RetrievedChunk(
                        chunk_id="c1_0",
                        doc_id=201,
                        title="血糖监测注意事项",
                        category="内分泌",
                        section="居家监测",
                        content="关注空腹血糖与餐后两小时血糖波动。",
                        score=0.05,
                    )
                ]
            if "发热" in query_text and "血糖" not in query_text:
                return [
                    RetrievedChunk(
                        chunk_id="c2_0",
                        doc_id=202,
                        title="成人发热居家护理",
                        category="全科",
                        section="补液退热",
                        content="发热期间注意补水休息并监测体温变化。",
                        score=0.05,
                    )
                ]
            return []

        async def get_chunks_by_doc_id(self, doc_id: int, limit: int = 8) -> list[RetrievedChunk]:
            _ = (doc_id, limit)
            return []

    class _BrokenReflectLlm:
        is_ready = True

        async def generate_structured(self, system_prompt: str, user_prompt: str, output_schema):
            _ = (system_prompt, user_prompt, output_schema)
            raise RuntimeError("simulated reflector failure")

    # 1、离线复合问题自动拆解为 2 条子查询并命中两篇文档
    offline_store = _CompoundStore(hit_split=True)
    offline_graph = build_consult_graph(
        milvus_store=offline_store,  # type: ignore[arg-type]
        embedding_service=_FakeEmbeddings(),  # type: ignore[arg-type]
    )
    offline_state = await offline_graph.ainvoke(
        {
            "user_id": 3004,
            "session_type": "GENERAL_QA",
            "endpoint_mode": "consult",
            "question": "平时血糖监测要注意什么，同时成人发热居家护理怎么做？",
            "history": [],
            "profile_summary": None,
            "library_docs": [],
            "uploaded_files": [],
        }
    )
    assert offline_state["crag_action"] == "decompose"
    assert offline_state["retrieval_attempts"] == 2
    assert offline_state["evidence_sufficient"] is True
    assert len(offline_store.queries) == 3

    # 2、在线反思抛异常时安全降级离线规则，且严格受限于最多 2 次检索轮次
    broken_store = _CompoundStore(hit_split=False)
    broken_graph = build_consult_graph(
        milvus_store=broken_store,  # type: ignore[arg-type]
        embedding_service=_FakeEmbeddings(),  # type: ignore[arg-type]
        llm_client=_BrokenReflectLlm(),  # type: ignore[arg-type]
    )
    broken_state = await broken_graph.ainvoke(
        {
            "user_id": 3005,
            "session_type": "GENERAL_QA",
            "endpoint_mode": "consult",
            "question": "平时血糖监测要注意什么，同时成人发热居家护理怎么做？",
            "history": [],
            "profile_summary": None,
            "library_docs": [],
            "uploaded_files": [],
        }
    )
    assert broken_state["retrieval_attempts"] == 2
    assert broken_state["evidence_sufficient"] is False
    assert broken_state["crag_action"] == "decompose"
