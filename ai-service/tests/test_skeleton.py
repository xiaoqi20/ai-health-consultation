"""Phase 4 工程骨架、内部鉴权、契约对齐与 LangGraph 编译自检测试。"""

import pytest
from httpx import AsyncClient

from app.core.config import Settings
from app.core.security import INTERNAL_TOKEN_HEADER
from app.graph.nodes import generator, grader, guardrail, retriever, rewriter
from app.graph.workflow import build_consult_graph
from app.schemas.consult import (
    ConsultGatewayRequest,
    ConsultGatewayResponse,
    ConsultReference,
    ConsultSummaryCard,
)
from app.schemas.rag import RagDocIndexRequest
from app.services.document_parser import DocumentParser
from app.services.embeddings import EmbeddingService
from app.services.llm_client import LlmClientService
from app.services.milvus_store import MilvusStore
from tests.conftest import TEST_INTERNAL_TOKEN

_VALID_CONSULT_PAYLOAD = {
    "userId": 1001,
    "sessionType": "GENERAL_QA",
    "question": "最近测量血压偏高，平时居家监测要注意什么？",
    "history": [{"role": "user", "content": "前两天有点头晕"}],
    "profileSummary": {
        "gender": "男",
        "bloodType": "O型",
        "heightCm": "175",
        "weightKg": "72",
        "allergies": ["青霉素"],
        "chronicDiseases": ["高血压"],
        "familyHistories": ["父亲高血压"],
    },
    "libraryDocs": [
        {
            "docId": 12,
            "title": "近期体检报告",
            "docTypeLabel": "体检报告",
            "visitDate": "2026-11-20",
            "remark": "血压波动",
        }
    ],
    "uploadedFiles": [
        {
            "fileId": 88,
            "fileName": "blood-pressure-log.png",
            "fileType": "image/png",
        }
    ],
}

_VALID_RAG_PAYLOAD = {
    "docId": 101,
    "title": "成人高血压居家监测与生活方式管理指南",
    "category": "慢病",
    "source": "国家基层高血压防治管理指南",
    "version": "v1.0",
    "fileExt": "md",
    "rawText": "成年人居家测量血压建议安静休息 5 分钟后取坐位测量。",
}


async def test_health_check_endpoint_returns_ok(client: AsyncClient) -> None:
    """GET /health 无需内部 Token 即可返回存活状态。"""
    resp = await client.get("/health")
    assert resp.status_code == 200
    body = resp.json()
    assert body["status"] == "ok"
    assert body["service"] == "ai-health-service"
    assert body["provider"] == "mock"


@pytest.mark.parametrize(
    ("method", "path", "json_body"),
    [
        ("POST", "/internal/ai/consult", _VALID_CONSULT_PAYLOAD),
        ("POST", "/internal/ai/analyze-record", _VALID_CONSULT_PAYLOAD),
        ("POST", "/internal/rag/docs", _VALID_RAG_PAYLOAD),
        ("DELETE", "/internal/rag/docs/101", None),
    ],
)
async def test_internal_routes_reject_missing_or_wrong_token(
    client: AsyncClient,
    method: str,
    path: str,
    json_body: dict | None,
) -> None:
    """所有 /internal/** 路由缺失或携带错误 X-Internal-Token 时均必须拒绝访问。"""
    missing_resp = await client.request(method, path, json=json_body)
    assert missing_resp.status_code == 401

    wrong_resp = await client.request(
        method,
        path,
        json=json_body,
        headers={INTERNAL_TOKEN_HEADER: "wrong-token"},
    )
    assert wrong_resp.status_code == 403


async def test_internal_routes_reject_when_server_token_unconfigured(
    unconfigured_client: AsyncClient,
) -> None:
    """服务端未配置内部共享令牌时一律拒绝访问，防止空密钥绕过。"""
    resp = await unconfigured_client.post(
        "/internal/ai/consult",
        json=_VALID_CONSULT_PAYLOAD,
        headers={INTERNAL_TOKEN_HEADER: ""},
    )
    assert resp.status_code == 401


@pytest.mark.parametrize(
    ("method", "path", "json_body"),
    [
        ("POST", "/internal/ai/consult", _VALID_CONSULT_PAYLOAD),
        ("POST", "/internal/ai/analyze-record", _VALID_CONSULT_PAYLOAD),
        ("POST", "/internal/rag/docs", _VALID_RAG_PAYLOAD),
        ("DELETE", "/internal/rag/docs/101", None),
    ],
)
async def test_internal_routes_return_501_placeholder_with_valid_token(
    client: AsyncClient,
    method: str,
    path: str,
    json_body: dict | None,
) -> None:
    """携带合法令牌并提交符合契约的入参时，骨架接口应返回约定 501 未实现状态。"""
    resp = await client.request(
        method,
        path,
        json=json_body,
        headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
    )
    assert resp.status_code == 501
    body = resp.json()
    assert body["code"] == 50100
    assert "TODO(Phase" in body["detail"]


def test_consult_schemas_align_with_java_camel_case_contract() -> None:
    """校验问诊入参与响应 Pydantic 模型在驼峰 JSON 下与 Java 网关完全一致。"""
    req = ConsultGatewayRequest.model_validate(_VALID_CONSULT_PAYLOAD)
    assert req.user_id == 1001
    assert req.profile_summary is not None
    assert req.profile_summary.blood_type == "O型"
    assert req.library_docs[0].doc_id == 12
    assert req.uploaded_files[0].file_id == 88

    resp_model = ConsultGatewayResponse(
        answer_text="参考文本",
        summary_card=ConsultSummaryCard(
            title="健康参考分析",
            focus_points=["注意休息"],
            references=[
                ConsultReference(source_type="KNOWLEDGE", source_id=101, title="高血压指南"),
            ],
            next_step_actions=["NEARBY_HOSPITAL", "EXP_CONSULT"],
            urgent_notice="出现胸痛请急诊就医。",
        ),
        disclaimer="以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。",
        provider="mock",
        degraded=False,
    )
    dumped = resp_model.model_dump(by_alias=True)
    assert set(dumped.keys()) == {
        "answerText",
        "summaryCard",
        "disclaimer",
        "provider",
        "degraded",
    }
    assert set(dumped["summaryCard"].keys()) == {
        "title",
        "focusPoints",
        "references",
        "nextStepActions",
        "urgentNotice",
    }


def test_langgraph_skeleton_compiles_with_expected_nodes() -> None:
    """校验原生 LangGraph StateGraph 五节点骨架可成功编译且不混入业务实现。"""
    compiled = build_consult_graph()
    graph_repr = compiled.get_graph()
    node_names = set(graph_repr.nodes.keys())
    assert {"guardrail", "rewriter", "retriever", "grader", "generator"}.issubset(node_names)


@pytest.mark.asyncio
async def test_skeleton_services_and_nodes_raise_not_implemented() -> None:
    """确保底层服务层与五节点均保持纯骨架签名，暂不执行业务逻辑。"""
    settings = Settings(ai_provider="mock", ai_internal_token=TEST_INTERNAL_TOKEN)

    parser = DocumentParser()
    with pytest.raises(NotImplementedError):
        parser.parse_and_split(RagDocIndexRequest.model_validate(_VALID_RAG_PAYLOAD))

    embeddings = EmbeddingService(settings)
    with pytest.raises(NotImplementedError):
        await embeddings.embed_query("血压")

    llm = LlmClientService(settings)
    with pytest.raises(NotImplementedError):
        await llm.generate_text("sys", "user")

    milvus = MilvusStore(settings)
    with pytest.raises(NotImplementedError):
        await milvus.delete_by_doc_id(101)

    for node_fn in (
        guardrail.guardrail_node,
        rewriter.rewriter_node,
        retriever.retriever_node,
        grader.grader_node,
        generator.generator_node,
    ):
        with pytest.raises(NotImplementedError):
            await node_fn({"question": "测试"})
