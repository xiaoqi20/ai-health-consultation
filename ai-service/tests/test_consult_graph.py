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
    校验急危重症关键词应直接短路触发独立急诊就医提示，不受会话模式限制且不强行附带分析卡片

    @param client 异步 HTTP 测试客户端
    @return None
    @author xiaoqi
    @date 2026-12-04
    """
    for session_type in ("GENERAL_QA", "SYMPTOM_ANALYSIS"):
        resp = await client.post(
            "/internal/ai/consult",
            json={
                "userId": 1001,
                "sessionType": session_type,
                "question": "突然觉得胸痛伴呼吸困难半小时了，怎么办？",
            },
            headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
        )
        assert resp.status_code == 200
        body = resp.json()
        assert body["replyType"] == "URGENT"
        assert body["summaryCard"] is None
        assert "急诊" in body["urgentNotice"]
        assert "急诊" in body["answerText"]
        assert "120" in body["answerText"]
        assert "确诊" not in body["answerText"]
        assert body["disclaimer"] == "以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。"


async def test_general_science_and_chitchat_return_plain_text_without_card(
    client: AsyncClient,
) -> None:
    """
    校验普通健康科普、饮食咨询与日常交流不展示健康参考分析卡片且无红色警示

    @param client 异步 HTTP 测试客户端
    @return None
    @author xiaoqi
    @date 2026-12-15
    """
    for question in ("感冒期间可以吃鸡蛋吗？", "好的，谢谢"):
        resp = await client.post(
            "/internal/ai/consult",
            json={
                "userId": 1001,
                "sessionType": "GENERAL_QA",
                "question": question,
            },
            headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
        )
        assert resp.status_code == 200
        body = resp.json()
        assert body["replyType"] == "TEXT"
        assert body["summaryCard"] is None
        assert body["urgentNotice"] == ""
        assert body["disclaimer"] == "以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。"


async def test_symptom_analysis_progressive_clarification_then_card_and_followup(
    client: AsyncClient,
) -> None:
    """
    校验症状分析渐进流程：简略描述先追问，补充细节后生成阶段性分析卡片，后续简单追问恢复普通气泡

    @param client 异步 HTTP 测试客户端
    @return None
    @author xiaoqi
    @date 2026-12-15
    """
    # 1、仅描述单一症状且缺少持续时间与部位：返回 CLARIFICATION 追问，不出卡片
    clarify_resp = await client.post(
        "/internal/ai/consult",
        json={
            "userId": 1001,
            "sessionType": "SYMPTOM_ANALYSIS",
            "question": "我最近有点头疼",
        },
        headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
    )
    assert clarify_resp.status_code == 200
    clarify_body = clarify_resp.json()
    assert clarify_body["replyType"] == "CLARIFICATION"
    assert clarify_body["summaryCard"] is None
    assert clarify_body["urgentNotice"] == ""
    assert "什么时候" in clarify_body["answerText"]

    # 2、补充时间、部位与伴随信息后：具备分析条件，展示 ANALYSIS 卡片（无红框）
    analysis_resp = await client.post(
        "/internal/ai/consult",
        json={
            "userId": 1001,
            "sessionType": "SYMPTOM_ANALYSIS",
            "question": "从前天开始太阳穴胀痛，伴有轻微头晕，没有发烧。",
            "history": [
                {"role": "USER", "content": "我最近有点头疼"},
                {"role": "ASSISTANT", "content": clarify_body["answerText"]},
            ],
        },
        headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
    )
    assert analysis_resp.status_code == 200
    analysis_body = analysis_resp.json()
    assert analysis_body["replyType"] == "ANALYSIS"
    assert analysis_body["urgentNotice"] == ""
    assert analysis_body["summaryCard"] is not None
    assert analysis_body["summaryCard"]["title"] == "健康参考分析"
    assert analysis_body["summaryCard"]["urgentNotice"] == ""

    # 3、已有分析后进行简单饮食追问：恢复 TEXT 对话气泡，不重复生成卡片
    followup_resp = await client.post(
        "/internal/ai/consult",
        json={
            "userId": 1001,
            "sessionType": "SYMPTOM_ANALYSIS",
            "question": "那喝温开水有用吗？",
            "history": [
                {"role": "USER", "content": "从前天开始太阳穴胀痛，伴有轻微头晕，没有发烧。"},
                {"role": "ASSISTANT", "content": analysis_body["answerText"]},
            ],
        },
        headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
    )
    assert followup_resp.status_code == 200
    followup_body = followup_resp.json()
    assert followup_body["replyType"] == "TEXT"
    assert followup_body["summaryCard"] is None


async def test_consult_hits_seed_knowledge_and_preserves_authorized_references(
    client: AsyncClient,
) -> None:
    """
    校验个人数据分析请求应命中预加载科普种子文档，并同时输出知识库与已授权个人资料引用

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
            "question": "请结合我的血压记录和档案，帮我综合分析平时居家测量血压有什么规范和注意事项？",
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
    assert body["replyType"] == "ANALYSIS"
    assert body["provider"] == "mock"
    assert body["degraded"] is False
    assert body["urgentNotice"] == ""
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
    assert body["replyType"] == "TEXT"
    assert body["summaryCard"] is None
    assert "暂无充分依据" in body["answerText"]
    assert "专业医师" in body["answerText"]


async def test_analyze_record_endpoint_returns_card_when_readable_and_hides_when_unreadable(
    client: AsyncClient,
) -> None:
    """
    校验病历分析在成功读取资料时展示梳理卡片，资料缺失或无法解析时不生成伪造分析卡片

    @param client 异步 HTTP 测试客户端
    @return None
    @author xiaoqi
    @date 2026-12-04
    """
    # 1、未提供任何资料或附件：返回 CLARIFICATION 引导上传，不展示卡片
    missing_resp = await client.post(
        "/internal/ai/analyze-record",
        json={
            "userId": 1002,
            "sessionType": "RECORD_ANALYSIS",
            "question": "帮我分析一下体检报告",
        },
        headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
    )
    assert missing_resp.status_code == 200
    assert missing_resp.json()["replyType"] == "CLARIFICATION"
    assert missing_resp.json()["summaryCard"] is None

    # 2、上传的附件无法解析且无可用正文：返回 TEXT 说明原因，不生成看似完整的卡片
    unreadable_resp = await client.post(
        "/internal/ai/analyze-record",
        json={
            "userId": 1002,
            "sessionType": "RECORD_ANALYSIS",
            "question": "帮我分析这张图",
            "uploadedFiles": [
                {
                    "fileId": 96,
                    "fileName": "blurry-scan.png",
                    "fileType": "image/png",
                }
            ],
        },
        headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
    )
    assert unreadable_resp.status_code == 200
    assert unreadable_resp.json()["replyType"] == "TEXT"
    assert unreadable_resp.json()["summaryCard"] is None

    # 3、提供可读的已解析文本资料：成功读取并输出病历资料参考梳理卡片
    resp = await client.post(
        "/internal/ai/analyze-record",
        json={
            "userId": 1002,
            "sessionType": "RECORD_ANALYSIS",
            "question": "请帮我梳理这份体检报告复查前需要注意什么？",
            "libraryDocs": [
                {
                    "docId": 21,
                    "title": "2026年度体检报告",
                    "docTypeLabel": "体检报告",
                    "visitDate": "2026-11-28",
                    "remark": "空腹血糖轻度波动",
                    "ocrText": "空腹血糖 6.4 mmol/L，建议控制饮食后复查。",
                }
            ],
        },
        headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
    )
    assert resp.status_code == 200
    body = resp.json()
    assert body["replyType"] == "ANALYSIS"
    assert body["urgentNotice"] == ""
    assert body["summaryCard"]["title"] == "病历资料参考梳理"
    assert body["summaryCard"]["urgentNotice"] == ""
    refs = body["summaryCard"]["references"]
    assert any(r["sourceType"] == "LIBRARY_DOC" and r["sourceId"] == 21 for r in refs)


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
    assert body["replyType"] == "TEXT"
    assert body["summaryCard"] is None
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
                "question": "请结合我的情况综合分析高血压居家测量血压有哪些注意事项？",
                "profileSummary": empty_profile,
            },
            headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
        )
        assert resp.status_code == 200
        assert resp.json()["replyType"] == "ANALYSIS"
        refs = resp.json()["summaryCard"]["references"]
        assert all(r["sourceType"] != "PROFILE" for r in refs)


async def test_consult_emits_profile_reference_when_basic_metrics_present(client: AsyncClient) -> None:
    """
    校验仅填有有效基础生理信息（如性别与身高）且发起分析时正常生成 PROFILE 引用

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
            "question": "请结合我的健康档案分析高血压居家测量需要注意什么？",
            "profileSummary": {
                "gender": "女",
                "heightCm": "165",
            },
        },
        headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
    )
    assert resp.status_code == 200
    assert resp.json()["replyType"] == "ANALYSIS"
    refs = resp.json()["summaryCard"]["references"]
    profile_refs = [r for r in refs if r["sourceType"] == "PROFILE"]
    assert len(profile_refs) == 1
    assert profile_refs[0]["title"] == "本人健康档案（已授权参考）"


async def test_consult_skips_llm_rewrite_for_first_turn_and_uses_it_for_followup(
    client: AsyncClient,
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """
    校验在线大模型就绪时，首轮提问不触发 generate_text 改写、多轮短追问触发改写，且普通科普防滥用卡片

    @param client 异步 HTTP 测试客户端
    @param monkeypatch Pytest 猴子补丁工具
    @return None
    @author xiaoqi
    @date 2026-12-15
    """
    from app.graph.nodes.generator import LlmConsultOutput
    from app.services.llm_client import LlmClientService

    rewrite_calls: list[str] = []

    monkeypatch.setattr(LlmClientService, "is_ready", property(lambda self: True))

    async def _fake_generate_text(self, system_prompt: str, user_prompt: str) -> str:
        rewrite_calls.append(user_prompt)
        return "高血压患者能否吃高钾水果 饮食禁忌"

    async def _fake_generate_structured(self, system_prompt: str, user_prompt: str, output_schema):
        # 故意模拟 LLM 在普通饮食科普中错返 ANALYSIS，验证后端防滥用兜底将其纠正为 TEXT
        return LlmConsultOutput(
            reply_type="ANALYSIS",
            answer_text="建议保持清淡低盐饮食并注意观察身体反应。",
            focus_points=["清淡低盐饮食", "监测血压变化"],
            next_step_actions=["NEARBY_HOSPITAL", "EXP_CONSULT"],
            visit_advice="如有不适请就诊。",
        )

    monkeypatch.setattr(LlmClientService, "generate_text", _fake_generate_text)
    monkeypatch.setattr(LlmClientService, "generate_structured", _fake_generate_structured)

    # 1、首轮无历史普通科普提问：不应触发 LLM 改写，且防滥用纠偏为 TEXT 无卡片
    first_resp = await client.post(
        "/internal/ai/consult",
        json={
            "userId": 1006,
            "sessionType": "GENERAL_QA",
            "question": "感冒期间可以吃鸡蛋吗？",
        },
        headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
    )
    assert first_resp.status_code == 200
    assert len(rewrite_calls) == 0
    assert first_resp.json()["replyType"] == "TEXT"
    assert first_resp.json()["summaryCard"] is None

    # 2、带对话历史的短指代追问应触发一次 LLM 改写
    followup_resp = await client.post(
        "/internal/ai/consult",
        json={
            "userId": 1006,
            "sessionType": "GENERAL_QA",
            "question": "那这个能吃吗？",
            "history": [
                {"role": "user", "content": "高血压居家饮食要注意什么？"},
                {"role": "assistant", "content": "建议控制钠盐摄入。"},
            ],
        },
        headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
    )
    assert followup_resp.status_code == 200
    assert len(rewrite_calls) == 1
    assert followup_resp.json()["replyType"] == "TEXT"
    assert followup_resp.json()["summaryCard"] is None
