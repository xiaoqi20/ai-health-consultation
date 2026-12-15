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
from app.schemas.rag import RagDocIndexRequest
from app.services.document_parser import DocumentParser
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
