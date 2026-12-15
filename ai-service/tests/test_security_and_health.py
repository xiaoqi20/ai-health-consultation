"""
内部鉴权、健康检查与 Java 网关驼峰 JSON 契约校验测试

@author xiaoqi
@date 2026-12-04
"""

import pytest
from httpx import AsyncClient

from app.core.config import Settings
from app.core.security import INTERNAL_TOKEN_HEADER
from app.schemas.consult import (
    ConsultGatewayRequest,
    ConsultGatewayResponse,
    ConsultReference,
    ConsultSummaryCard,
)
from app.services.llm_client import LlmClientService
from tests.conftest import TEST_INTERNAL_TOKEN

# 标准健康问诊测试请求载荷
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

# 标准 RAG 知识库文档入库测试载荷
_VALID_RAG_PAYLOAD = {
    "docId": 201,
    "title": "成人高血压居家监测与生活方式管理指南",
    "category": "慢病",
    "source": "国家基层高血压防治管理指南",
    "version": "v1.0",
    "fileExt": "md",
    "rawText": "成年人居家测量血压建议安静休息 5 分钟后取坐位测量。",
}


async def test_health_check_endpoint_returns_ok(client: AsyncClient) -> None:
    """
    校验 GET /health 无需内部 Token 即可返回存活状态

    @param client 异步 HTTP 测试客户端
    @return None
    @author xiaoqi
    @date 2026-12-04
    """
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
        ("DELETE", "/internal/rag/docs/201", None),
    ],
)
async def test_internal_routes_reject_missing_or_wrong_token(
    client: AsyncClient,
    method: str,
    path: str,
    json_body: dict | None,
) -> None:
    """
    校验所有 /internal/** 路由缺失或携带错误 X-Internal-Token 时均必须拒绝访问

    @param client 异步 HTTP 测试客户端
    @param method 请求方法
    @param path 目标路由路径
    @param json_body 请求 JSON 体
    @return None
    @author xiaoqi
    @date 2026-12-04
    """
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
    """
    校验服务端未配置内部共享令牌时一律拒绝访问，防止空密钥绕过

    @param unconfigured_client 未配置密钥的异步测试客户端
    @return None
    @author xiaoqi
    @date 2026-12-04
    """
    resp = await unconfigured_client.post(
        "/internal/ai/consult",
        json=_VALID_CONSULT_PAYLOAD,
        headers={INTERNAL_TOKEN_HEADER: ""},
    )
    assert resp.status_code == 401


def test_consult_schemas_align_with_java_camel_case_contract() -> None:
    """
    校验问诊入参与响应 Pydantic 模型在驼峰 JSON 下与 Java 网关完全一致

    @return None
    @author xiaoqi
    @date 2026-12-04
    """
    req = ConsultGatewayRequest.model_validate(_VALID_CONSULT_PAYLOAD)
    assert req.user_id == 1001
    assert req.profile_summary is not None
    assert req.profile_summary.blood_type == "O型"
    assert req.library_docs[0].doc_id == 12
    assert req.uploaded_files[0].file_id == 88

    resp_model = ConsultGatewayResponse(
        reply_type="ANALYSIS",
        answer_text="参考文本",
        summary_card=ConsultSummaryCard(
            title="健康参考分析",
            focus_points=["注意休息"],
            references=[
                ConsultReference(source_type="KNOWLEDGE", source_id=1001, title="高血压指南"),
            ],
            next_step_actions=["NEARBY_HOSPITAL", "EXP_CONSULT"],
            visit_advice="如持续偏高请预约心内科复查。",
            urgent_notice="",
        ),
        urgent_notice="",
        disclaimer="以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。",
        provider="mock",
        degraded=False,
    )
    dumped = resp_model.model_dump(by_alias=True)
    assert set(dumped.keys()) == {
        "replyType",
        "answerText",
        "summaryCard",
        "urgentNotice",
        "disclaimer",
        "provider",
        "degraded",
    }
    assert set(dumped["summaryCard"].keys()) == {
        "title",
        "focusPoints",
        "references",
        "nextStepActions",
        "visitAdvice",
        "urgentNotice",
    }
    assert dumped["summaryCard"]["references"][0]["sourceType"] == "KNOWLEDGE"

    text_resp = ConsultGatewayResponse(
        reply_type="TEXT",
        answer_text="普通健康科普答复",
        summary_card=None,
        urgent_notice="",
        disclaimer="以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。",
        provider="mock",
        degraded=False,
    ).model_dump(by_alias=True)
    assert text_resp["replyType"] == "TEXT"
    assert text_resp["summaryCard"] is None
    assert text_resp["urgentNotice"] == ""


async def test_llm_client_initialize_reasoning_effort_vs_temperature(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """
    校验配置推理思考强度时仅传递 reasoning_effort 并省略 temperature，留空时保留默认温度

    @param monkeypatch pytest 猴子补丁夹具
    @return None
    @author xiaoqi
    @date 2026-12-15
    """
    captured_kwargs: list[dict[str, object]] = []

    def fake_chat_openai(**kwargs: object) -> object:
        captured_kwargs.append(kwargs)
        return object()

    monkeypatch.setattr("app.services.llm_client.ChatOpenAI", fake_chat_openai)

    high_settings = Settings(
        ai_provider="openai",
        llm_api_key="test-key",
        llm_model="gpt-6.3-astra",
        llm_reasoning_effort="high",
    )
    high_client = LlmClientService(high_settings)
    await high_client.initialize()
    assert captured_kwargs[0]["reasoning_effort"] == "high"
    assert "temperature" not in captured_kwargs[0]

    default_settings = Settings(
        ai_provider="openai",
        llm_api_key="test-key",
        llm_model="deepseek-chat",
        llm_reasoning_effort="",
    )
    default_client = LlmClientService(default_settings)
    await default_client.initialize()
    assert captured_kwargs[1]["temperature"] == 0.2
    assert "reasoning_effort" not in captured_kwargs[1]
