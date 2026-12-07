"""
LangGraph 五节点问诊引擎、安全护栏、引用溯源与病历分析端到端测试

@author xiaoqi
@date 2026-12-04
"""

import pytest
from httpx import AsyncClient

from app.api.deps import get_container
from app.core.security import INTERNAL_TOKEN_HEADER
from app.graph.workflow import build_consult_graph
from tests.conftest import TEST_INTERNAL_TOKEN


def test_langgraph_compiles_with_five_nodes() -> None:
    """
    校验原生 LangGraph StateGraph 五节点及条件边可正常编译

    @return None
    @author xiaoqi
    @date 2026-12-04
    """
    compiled = build_consult_graph()
    graph_repr = compiled.get_graph()
    node_names = set(graph_repr.nodes.keys())
    assert {"guardrail", "rewriter", "retriever", "grader", "generator"}.issubset(node_names)


async def test_urgent_guardrail_short_circuits_with_emergency_notice(client: AsyncClient) -> None:
    """
    校验急危重症关键词应直接短路触发急诊就医提示，且不编造临床诊断或概率

    @param client 异步 HTTP 测试客户端
    @return None
    @author xiaoqi
    @date 2026-12-04
    """
    resp = await client.post(
        "/internal/ai/consult",
        json={
            "userId": 1001,
            "sessionType": "SYMPTOM_ANALYSIS",
            "question": "突然觉得胸痛伴呼吸困难半小时了，怎么办？",
        },
        headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
    )
    assert resp.status_code == 200
    body = resp.json()
    assert "急诊" in body["answerText"]
    assert "120" in body["answerText"]
    assert body["summaryCard"]["title"] == "紧急线下就医提醒"
    assert "急诊" in body["summaryCard"]["urgentNotice"]
    assert "确诊" not in body["answerText"]
    assert body["disclaimer"] == "以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。"


async def test_consult_hits_seed_knowledge_and_preserves_authorized_references(
    client: AsyncClient,
) -> None:
    """
    校验常规健康提问应命中预加载科普种子文档，并同时输出知识库与已授权个人资料引用

    @param client 异步 HTTP 测试客户端
    @return None
    @author xiaoqi
    @date 2026-12-04
    """
    resp = await client.post(
        "/internal/ai/consult",
        json={
            "userId": 1001,
            "sessionType": "GENERAL_QA",
            "question": "高血压平时居家测量血压有什么规范和注意事项？",
            "history": [{"role": "user", "content": "最近早晨测血压有点波动"}],
            "profileSummary": {
                "gender": "男",
                "bloodType": "O型",
                "allergies": ["青霉素"],
                "chronicDiseases": ["高血压"],
                "familyHistories": ["父亲高血压"],
            },
            "libraryDocs": [
                {
                    "docId": 12,
                    "title": "近期心内科随访记录",
                    "docTypeLabel": "病历",
                    "visitDate": "2026-11-20",
                    "remark": "嘱咐居家监测血压",
                }
            ],
        },
        headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
    )
    assert resp.status_code == 200
    body = resp.json()
    assert body["provider"] == "mock"
    assert body["degraded"] is False
    assert "青霉素" in body["answerText"]

    refs = body["summaryCard"]["references"]
    ref_types = {r["sourceType"] for r in refs}
    assert "LIBRARY_DOC" in ref_types
    assert "PROFILE" in ref_types
    assert "KNOWLEDGE" in ref_types
    assert any(r["sourceType"] == "KNOWLEDGE" and r["sourceId"] == 1001 for r in refs)
    assert body["summaryCard"]["nextStepActions"] == ["NEARBY_HOSPITAL", "EXP_CONSULT"]


async def test_consult_with_insufficient_evidence_gives_conservative_guidance(
    client: AsyncClient,
) -> None:
    """
    校验检索资料不足时严禁编造医学结论，必须明确提示暂无充分依据并建议咨询专业医师

    @param client 异步 HTTP 测试客户端
    @return None
    @author xiaoqi
    @date 2026-12-04
    """
    resp = await client.post(
        "/internal/ai/consult",
        json={
            "userId": 1001,
            "sessionType": "GENERAL_QA",
            "question": "外星量子磁场能量石贴在手腕上能不能根治遗传性脱发？",
        },
        headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
    )
    assert resp.status_code == 200
    body = resp.json()
    assert "暂无充分依据" in body["answerText"]
    assert "专业医师" in body["answerText"]
    knowledge_refs = [
        r for r in body["summaryCard"]["references"] if r["sourceType"] == "KNOWLEDGE"
    ]
    assert knowledge_refs == []


async def test_analyze_record_endpoint_returns_structured_record_summary(
    client: AsyncClient,
) -> None:
    """
    校验病历参考分析接口返回病历梳理卡片，携带附件溯源并提示由接诊医生结合原件评估

    @param client 异步 HTTP 测试客户端
    @return None
    @author xiaoqi
    @date 2026-12-04
    """
    resp = await client.post(
        "/internal/ai/analyze-record",
        json={
            "userId": 1002,
            "sessionType": "RECORD_ANALYSIS",
            "question": "请帮我梳理这份体检报告和化验单复查前需要注意什么？",
            "libraryDocs": [
                {
                    "docId": 21,
                    "title": "2026年度体检报告",
                    "docTypeLabel": "体检报告",
                    "visitDate": "2026-11-28",
                    "remark": "空腹血糖轻度波动",
                }
            ],
            "uploadedFiles": [
                {
                    "fileId": 95,
                    "fileName": "lab-report.pdf",
                    "fileType": "application/pdf",
                }
            ],
        },
        headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
    )
    assert resp.status_code == 200
    body = resp.json()
    assert body["summaryCard"]["title"] == "病历资料参考梳理"
    assert "接诊医生结合原件评估" in body["answerText"]
    refs = body["summaryCard"]["references"]
    assert any(r["sourceType"] == "LIBRARY_DOC" and r["sourceId"] == 21 for r in refs)
    assert any(r["sourceType"] == "UPLOAD_FILE" and r["sourceId"] == 95 for r in refs)


async def test_llm_runtime_failure_degrades_gracefully(
    client: AsyncClient,
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """
    校验模拟外部大模型异常时触发安全降级（degraded=True）而非向调用方返回错误

    @param client 异步 HTTP 测试客户端
    @param monkeypatch pytest 属性注入夹具
    @return None
    @author xiaoqi
    @date 2026-12-04
    """
    async def _fake_client_app_request():
        """
        触发应用健康检查以确保测试容器完成初始化

        @return HTTP 健康检查响应
        @author xiaoqi
        @date 2026-12-04
        """
        return await client.get("/health")

    await _fake_client_app_request()

    # 通过 monkeypatch 模拟大模型客户端处于就绪态但结构化调用超时
    from app.services.llm_client import LlmClientService

    monkeypatch.setattr(LlmClientService, "is_ready", property(lambda self: True))

    async def _raise_timeout(*args, **kwargs):
        """
        模拟上游大模型请求超时异常

        @param args 位置参数占位
        @param kwargs 关键字参数占位
        @return 无返回值，直接抛出 TimeoutError
        @author xiaoqi
        @date 2026-12-04
        """
        raise TimeoutError("simulated upstream llm timeout")

    monkeypatch.setattr(LlmClientService, "generate_text", _raise_timeout)
    monkeypatch.setattr(LlmClientService, "generate_structured", _raise_timeout)

    resp = await client.post(
        "/internal/ai/consult",
        json={
            "userId": 1003,
            "sessionType": "GENERAL_QA",
            "question": "高血压居家测血压前要休息几分钟？",
        },
        headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
    )
    assert resp.status_code == 200
    body = resp.json()
    assert body["degraded"] is True
    assert body["provider"] == "fallback"
    assert "以上内容仅供健康参考" in body["disclaimer"]
    assert get_container is not None


async def test_consult_ignores_empty_or_placeholder_profile_summary(client: AsyncClient) -> None:
    """
    校验传入空字典或仅含 UNKNOWN 占位符的 profileSummary 时，不生成 PROFILE 引用

    @param client 异步 HTTP 测试客户端
    @return None
    @author xiaoqi
    @date 2026-12-07
    """
    for empty_profile in (
        {},
        {
            "gender": "UNKNOWN",
            "bloodType": "UNKNOWN",
            "heightCm": "",
            "weightKg": "",
            "allergies": [],
            "chronicDiseases": [],
            "familyHistories": [],
        },
    ):
        resp = await client.post(
            "/internal/ai/consult",
            json={
                "userId": 1004,
                "sessionType": "GENERAL_QA",
                "question": "高血压平时居家测量血压有什么规范和注意事项？",
                "profileSummary": empty_profile,
            },
            headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
        )
        assert resp.status_code == 200
        refs = resp.json()["summaryCard"]["references"]
        assert all(r["sourceType"] != "PROFILE" for r in refs)


async def test_consult_emits_profile_reference_when_basic_metrics_present(client: AsyncClient) -> None:
    """
    校验仅填有有效基础生理信息（如性别与身高）时正常生成 PROFILE 引用

    @param client 异步 HTTP 测试客户端
    @return None
    @author xiaoqi
    @date 2026-12-07
    """
    resp = await client.post(
        "/internal/ai/consult",
        json={
            "userId": 1005,
            "sessionType": "GENERAL_QA",
            "question": "高血压平时居家测量血压有什么规范和注意事项？",
            "profileSummary": {
                "gender": "女",
                "heightCm": "165",
            },
        },
        headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
    )
    assert resp.status_code == 200
    refs = resp.json()["summaryCard"]["references"]
    profile_refs = [r for r in refs if r["sourceType"] == "PROFILE"]
    assert len(profile_refs) == 1
    assert profile_refs[0]["title"] == "本人健康档案（已授权参考）"
