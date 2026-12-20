"""
内部流式问诊路由、正文-尾部协议解析与安全降级测试

@author xiaoqi
@date 2026-12-16
"""

import asyncio
import json
from collections.abc import AsyncIterator

import pytest
from httpx import AsyncClient

from app.core.security import INTERNAL_TOKEN_HEADER
from app.graph.streaming import (
    MAX_TAIL_CHARS,
    SUMMARY_MARKER,
    StreamTailMeta,
    TailStreamParser,
)
from app.services.llm_client import LlmClientService
from tests.conftest import TEST_INTERNAL_TOKEN

# 统一医疗安全免责声明（与生成节点口径一致）
DISCLAIMER = "以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。"


def _parse_sse(text: str) -> list[tuple[str, dict]]:
    """
    解析 SSE 响应文本为事件名与 JSON 载荷列表

    @param text SSE 响应正文
    @return [(事件名, 载荷字典)] 列表
    @author xiaoqi
    @date 2026-12-16
    """
    events: list[tuple[str, dict]] = []
    for block in text.split("\n\n"):
        stripped = block.strip("\n")
        if not stripped:
            continue
        event_name: str | None = None
        data_lines: list[str] = []
        for line in stripped.splitlines():
            if line.startswith("event: "):
                event_name = line[7:].strip()
            elif line.startswith("data: "):
                data_lines.append(line[6:])
        if event_name:
            events.append((event_name, json.loads("\n".join(data_lines))))
    return events


async def _post_stream(
    client: AsyncClient,
    question: str,
    *,
    session_type: str = "GENERAL_QA",
    **extra: object,
) -> list[tuple[str, dict]]:
    """
    发起内部流式问诊请求并解析全部 SSE 事件

    @param client 异步 HTTP 测试客户端
    @param question 提问文本
    @param session_type 会话模式
    @param extra 附加请求字段（如 profileSummary）
    @return [(事件名, 载荷字典)] 列表
    @author xiaoqi
    @date 2026-12-16
    """
    resp = await client.post(
        "/internal/ai/consult/stream",
        json={"userId": 2001, "sessionType": session_type, "question": question, **extra},
        headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
    )
    assert resp.status_code == 200
    assert resp.headers["content-type"].startswith("text/event-stream")
    return _parse_sse(resp.text)


def _join_deltas(events: list[tuple[str, dict]]) -> str:
    """
    拼接全部正文增量事件

    @param events SSE 事件列表
    @return 正文增量拼接结果
    @author xiaoqi
    @date 2026-12-16
    """
    return "".join(payload.get("content", "") for name, payload in events if name == "delta")


def _install_fake_stream(monkeypatch: pytest.MonkeyPatch, chunks: list[str]) -> None:
    """
    将大模型客户端替换为可控慢速流式输出

    @param monkeypatch Pytest 猴子补丁工具
    @param chunks 依次产出的模型增量文本
    @author xiaoqi
    @date 2026-12-16
    """

    async def _fake_stream_text(
        self: LlmClientService,
        system_prompt: str,
        user_prompt: str,
    ) -> AsyncIterator[str]:
        """
        模拟可控慢速模型增量输出

        @param self 客户端实例
        @param system_prompt 系统提示词
        @param user_prompt 用户提示词
        @return 模型增量文本异步迭代器
        @author xiaoqi
        @date 2026-12-16
        """
        _ = (self, system_prompt, user_prompt)
        for chunk in chunks:
            await asyncio.sleep(0)
            yield chunk

    monkeypatch.setattr(LlmClientService, "is_ready", property(lambda self: True))
    monkeypatch.setattr(LlmClientService, "stream_text", _fake_stream_text)


def test_tail_parser_handles_marker_split_at_every_position() -> None:
    """
    校验分隔标记在任意字符位置被切开时正文与元数据均能正确分离

    @return None
    @author xiaoqi
    @date 2026-12-16
    """
    body_expected = "普通回答第一句。第二句给出建议。"
    sample = (
        f"{body_expected}\n{SUMMARY_MARKER}\n"
        '{"replyType":"ANALYSIS","focusPoints":["要点一"],'
        '"nextStepActions":["NEARBY_HOSPITAL"],"visitAdvice":"建议复诊"}'
    )
    for split in range(len(sample) + 1):
        parser = TailStreamParser()
        pieces = parser.feed(sample[:split]) + parser.feed(sample[split:])
        tail_pieces, body, meta, degraded = parser.finish()
        pieces += tail_pieces

        assert "".join(pieces) == body
        assert body.strip() == body_expected
        assert degraded is False
        assert isinstance(meta, StreamTailMeta)
        assert meta.reply_type == "ANALYSIS"
        assert meta.focus_points == ["要点一"]
        assert all(SUMMARY_MARKER not in piece and '"replyType"' not in piece for piece in pieces)


def test_tail_parser_supports_crlf_and_fenced_tail() -> None:
    """
    校验 CRLF 换行与代码围栏包裹的尾部元数据均可被正确解析

    @return None
    @author xiaoqi
    @date 2026-12-16
    """
    sample = f"第一句。\r\n{SUMMARY_MARKER}\r\n```json\r\n{{\"replyType\":\"TEXT\"}}\r\n```\r\n"
    parser = TailStreamParser()
    pieces = parser.feed(sample)
    tail_pieces, body, meta, degraded = parser.finish()
    pieces += tail_pieces

    assert "".join(pieces) == body
    assert body.strip() == "第一句。"
    assert degraded is False
    assert meta is not None and meta.reply_type == "TEXT"


def test_tail_parser_marks_missing_duplicate_and_truncated_tail_degraded() -> None:
    """
    校验无标记、重复标记与截断 JSON 均降级为纯正文且不泄漏元数据

    @return None
    @author xiaoqi
    @date 2026-12-16
    """
    cases = [
        "只有正文，没有分隔标记。",
        f"正文一句。\n{SUMMARY_MARKER}\n{{\"replyType\":\"TEXT\"}}\n{SUMMARY_MARKER}\n{{\"replyType\":\"TEXT\"}}",
        f"正文一句。\n{SUMMARY_MARKER}\n{{\"replyType\":\"ANALYSIS\",\"focusPoints\":[",
    ]
    for sample in cases:
        parser = TailStreamParser()
        pieces = parser.feed(sample)
        tail_pieces, body, meta, degraded = parser.finish()
        pieces += tail_pieces

        assert "".join(pieces) == body
        assert degraded is True
        assert meta is None
        assert all(SUMMARY_MARKER not in piece and '"replyType"' not in piece for piece in pieces)
        assert body.startswith("正文一句。") or body.startswith("只有正文")


def test_tail_parser_isolates_bare_json_without_marker() -> None:
    """
    校验缺少分隔标记的尾部裸 JSON（含代码围栏）被隔离，不当作正文推送

    @return None
    @author xiaoqi
    @date 2026-12-16
    """
    samples = [
        '正文一句。\n{"replyType":"ANALYSIS","focusPoints":["不该展示"]}',
        '正文一句。\n```json\n{"replyType":"TEXT"}\n```',
    ]
    for sample in samples:
        parser = TailStreamParser()
        pieces = parser.feed(sample)
        tail_pieces, body, meta, degraded = parser.finish()
        pieces += tail_pieces

        assert "".join(pieces) == body
        assert degraded is True
        assert meta is None
        assert body.strip() == "正文一句。"
        assert all('"replyType"' not in piece and "```" not in piece for piece in pieces)


def test_tail_parser_rejects_overlong_tail() -> None:
    """
    校验超过 8 KiB 的尾部元数据按异常处理并降级

    @return None
    @author xiaoqi
    @date 2026-12-16
    """
    oversized = '{"replyType":"TEXT","focusPoints":["' + ("x" * (MAX_TAIL_CHARS + 10)) + '"]}'
    parser = TailStreamParser()
    pieces = parser.feed(f"正文一句。\n{SUMMARY_MARKER}\n{oversized}")
    tail_pieces, body, meta, degraded = parser.finish()
    pieces += tail_pieces

    assert "".join(pieces) == body
    assert degraded is True
    assert meta is None
    assert body.strip() == "正文一句。"


async def test_stream_mock_general_question_returns_result_without_delta(client: AsyncClient) -> None:
    """
    校验离线模板路径直接返回 TEXT 结果终态且没有正文增量

    @param client 异步 HTTP 测试客户端
    @return None
    @author xiaoqi
    @date 2026-12-16
    """
    events = await _post_stream(client, "感冒期间可以吃鸡蛋吗？")
    names = [name for name, _ in events]

    assert "result" in names
    assert "error" not in names
    assert "delta" not in names
    result = next(payload for name, payload in events if name == "result")
    assert result["replyType"] == "TEXT"
    assert result["summaryCard"] is None
    assert result["urgentNotice"] == ""
    assert result["disclaimer"] == DISCLAIMER
    assert result["degraded"] is False


async def test_stream_urgent_short_circuits_without_generation(client: AsyncClient) -> None:
    """
    校验急危重症短路不调用生成模型，直接返回独立紧急提示且无正文增量

    @param client 异步 HTTP 测试客户端
    @return None
    @author xiaoqi
    @date 2026-12-16
    """
    events = await _post_stream(client, "突然觉得胸痛伴呼吸困难半小时了，怎么办？")
    names = [name for name, _ in events]

    assert "delta" not in names
    result = next(payload for name, payload in events if name == "result")
    assert result["replyType"] == "URGENT"
    assert result["summaryCard"] is None
    assert "急诊" in result["urgentNotice"]
    assert "120" in result["answerText"]


async def test_stream_record_mode_missing_documents_does_not_generate_card(client: AsyncClient) -> None:
    """
    校验病历分析缺少资料时仅返回诚实追问，不生成分析卡片

    @param client 异步 HTTP 测试客户端
    @return None
    @author xiaoqi
    @date 2026-12-16
    """
    events = await _post_stream(
        client,
        "请帮我分析一下这份检查报告",
        session_type="RECORD_ANALYSIS",
    )
    result = next(payload for name, payload in events if name == "result")
    assert result["replyType"] == "CLARIFICATION"
    assert result["summaryCard"] is None
    assert result["urgentNotice"] == ""


async def test_stream_slow_model_emits_deltas_then_analysis_result(
    client: AsyncClient,
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """
    校验可控慢速模型下正文增量先于结果到达，尾部分析要点与合法入口被服务端校准

    @param client 异步 HTTP 测试客户端
    @param monkeypatch Pytest 猴子补丁工具
    @return None
    @author xiaoqi
    @date 2026-12-16
    """
    body = (
        "结合您已授权的健康档案，建议每日固定时间测量血压。"
        "测量前静坐休息五分钟后读数。"
        "若连续多次偏高，请携带记录复诊。"
    )
    tail = (
        '{"replyType":"ANALYSIS","focusPoints":["固定时间测量","测量前静坐 5 分钟"],'
        '"nextStepActions":["NEARBY_HOSPITAL","INVALID_ACTION"],"visitAdvice":"持续异常时建议复诊。"}'
    )
    chunks = [body[index : index + 7] for index in range(0, len(body), 7)]
    chunks += [f"\n{SUMMARY_MARKER}\n", tail]
    _install_fake_stream(monkeypatch, chunks)

    events = await _post_stream(
        client,
        "请结合我的健康档案综合分析高血压居家测量需要注意什么？",
        profileSummary={"gender": "女", "heightCm": "165"},
    )
    names = [name for name, _ in events]
    deltas = _join_deltas(events)

    assert "error" not in names
    assert deltas == body
    assert all(SUMMARY_MARKER not in piece and '"replyType"' not in piece for piece in deltas.splitlines())
    delta_index = names.index("delta")
    result_index = names.index("result")
    assert delta_index < result_index

    result = events[result_index][1]
    assert result["replyType"] == "ANALYSIS"
    assert result["answerText"] == body
    assert result["degraded"] is False
    card = result["summaryCard"]
    assert card["focusPoints"] == ["固定时间测量", "测量前静坐 5 分钟"]
    assert card["nextStepActions"] == ["NEARBY_HOSPITAL"]
    assert card["visitAdvice"] == "持续异常时建议复诊。"
    assert any(ref["sourceType"] == "PROFILE" for ref in card["references"])


async def test_stream_invalid_tail_keeps_body_and_degrades_to_text(
    client: AsyncClient,
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """
    校验模型尾部指定 URGENT 等非法类型时保留正文并降级为 TEXT

    @param client 异步 HTTP 测试客户端
    @param monkeypatch Pytest 猴子补丁工具
    @return None
    @author xiaoqi
    @date 2026-12-16
    """
    body = "感冒期间可以适量吃鸡蛋，注意清淡烹饪。"
    _install_fake_stream(
        monkeypatch,
        [body, f"\n{SUMMARY_MARKER}\n", '{"replyType":"URGENT"}'],
    )

    events = await _post_stream(client, "感冒期间可以吃鸡蛋吗？")
    result = next(payload for name, payload in events if name == "result")

    assert _join_deltas(events) == body
    assert result["replyType"] == "TEXT"
    assert result["answerText"] == body
    assert result["summaryCard"] is None
    assert result["degraded"] is True


async def test_stream_analysis_veto_degrades_to_text(
    client: AsyncClient,
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """
    校验普通科普问题即便模型要求 ANALYSIS，也会被服务端否决并标记降级

    @param client 异步 HTTP 测试客户端
    @param monkeypatch Pytest 猴子补丁工具
    @return None
    @author xiaoqi
    @date 2026-12-16
    """
    body = "感冒期间可以适量吃鸡蛋，注意清淡烹饪。"
    tail = '{"replyType":"ANALYSIS","focusPoints":["清淡烹饪"],"nextStepActions":[],"visitAdvice":""}'
    _install_fake_stream(monkeypatch, [body, f"\n{SUMMARY_MARKER}\n", tail])

    events = await _post_stream(client, "感冒期间可以吃鸡蛋吗？")
    result = next(payload for name, payload in events if name == "result")

    assert result["replyType"] == "TEXT"
    assert result["summaryCard"] is None
    assert result["degraded"] is True


async def test_stream_break_after_body_terminates_with_error(
    client: AsyncClient,
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """
    校验正文已发出后模型断流只发送 error 终止事件，不伪造成功终态

    @param client 异步 HTTP 测试客户端
    @param monkeypatch Pytest 猴子补丁工具
    @return None
    @author xiaoqi
    @date 2026-12-16
    """
    monkeypatch.setattr(LlmClientService, "is_ready", property(lambda self: True))

    async def _broken_stream(
        self: LlmClientService,
        system_prompt: str,
        user_prompt: str,
    ) -> AsyncIterator[str]:
        """
        模拟正文发出后上游断流

        @param self 客户端实例
        @param system_prompt 系统提示词
        @param user_prompt 用户提示词
        @return 模型增量文本异步迭代器
        @author xiaoqi
        @date 2026-12-16
        """
        _ = (self, system_prompt, user_prompt)
        yield "已经展示的正文。"
        raise RuntimeError("simulated upstream stream broken")

    monkeypatch.setattr(LlmClientService, "stream_text", _broken_stream)

    events = await _post_stream(client, "感冒期间可以吃鸡蛋吗？")
    names = [name for name, _ in events]

    assert "result" not in names
    assert _join_deltas(events) == "已经展示的正文。"
    error = next(payload for name, payload in events if name == "error")
    assert error["code"] == "RESULT_INCOMPLETE"
    assert error["retryable"] is True


async def test_graph_stream_cancel_stops_upstream_generation() -> None:
    """
    校验关闭图流式迭代后上游模型流立即被取消，不继续消费模型输出

    @return None
    @author xiaoqi
    @date 2026-12-16
    """
    from app.core.config import Settings
    from app.graph.workflow import build_consult_graph

    upstream_closed = asyncio.Event()

    class _EndlessLlm:
        """模拟持续输出直到被取消的大模型客户端"""

        is_ready = True

        async def stream_text(
            self,
            system_prompt: str,
            user_prompt: str,
        ) -> AsyncIterator[str]:
            """
            模拟持续输出直到被取消的上游模型流

            @param system_prompt 系统提示词
            @param user_prompt 用户提示词
            @return 模型增量文本异步迭代器
            @author xiaoqi
            @date 2026-12-16
            """
            _ = (system_prompt, user_prompt)
            try:
                yield "已经展示的第一句。"
                await asyncio.sleep(30)
                yield "取消后不应继续输出。"
            finally:
                upstream_closed.set()

    settings = Settings(ai_provider="openai", llm_api_key="fake-key", milvus_enabled=False)
    graph = build_consult_graph(llm_client=_EndlessLlm(), settings=settings)
    stream = graph.astream(
        {
            "user_id": 2001,
            "session_type": "GENERAL_QA",
            "endpoint_mode": "consult",
            "streaming": True,
            "question": "感冒期间可以吃鸡蛋吗？",
            "history": [],
            "profile_summary": None,
            "library_docs": [],
            "uploaded_files": [],
        },
        stream_mode=["updates", "custom"],
        version="v2",
    )
    try:
        async for item in stream:
            data = item.get("data") if isinstance(item, dict) else None
            if item.get("type") == "custom" and isinstance(data, dict) and data.get("type") == "delta":
                break
    finally:
        await stream.aclose()

    await asyncio.wait_for(upstream_closed.wait(), timeout=3)


async def test_stream_empty_body_terminates_with_error(
    client: AsyncClient,
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """
    校验模型只输出尾部元数据而没有可信正文时返回 error，不伪造成功终态

    @param client 异步 HTTP 测试客户端
    @param monkeypatch Pytest 猴子补丁工具
    @return None
    @author xiaoqi
    @date 2026-12-16
    """
    _install_fake_stream(
        monkeypatch,
        [f"{SUMMARY_MARKER}\n", '{"replyType":"TEXT"}'],
    )

    events = await _post_stream(client, "感冒期间可以吃鸡蛋吗？")
    names = [name for name, _ in events]

    assert "result" not in names
    assert "delta" not in names
    error = next(payload for name, payload in events if name == "error")
    assert error["code"] == "RESULT_INCOMPLETE"
    assert error["retryable"] is True


async def test_stream_failure_before_body_returns_degraded_result(
    client: AsyncClient,
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """
    校验正文发出前上游失败时沿用安全降级模板，不发送错误终态

    @param client 异步 HTTP 测试客户端
    @param monkeypatch Pytest 猴子补丁工具
    @return None
    @author xiaoqi
    @date 2026-12-16
    """
    monkeypatch.setattr(LlmClientService, "is_ready", property(lambda self: True))

    async def _fail_before_body(
        self: LlmClientService,
        system_prompt: str,
        user_prompt: str,
    ) -> AsyncIterator[str]:
        """
        模拟正文发出前即失败的上游流

        @param self 客户端实例
        @param system_prompt 系统提示词
        @param user_prompt 用户提示词
        @return 模型增量文本异步迭代器
        @author xiaoqi
        @date 2026-12-16
        """
        _ = (self, system_prompt, user_prompt)
        raise RuntimeError("simulated upstream unavailable")
        yield ""  # pragma: no cover

    monkeypatch.setattr(LlmClientService, "stream_text", _fail_before_body)

    events = await _post_stream(client, "感冒期间可以吃鸡蛋吗？")
    names = [name for name, _ in events]

    assert "delta" not in names
    assert "error" not in names
    result = next(payload for name, payload in events if name == "result")
    assert result["replyType"] == "TEXT"
    assert result["summaryCard"] is None
    assert result["degraded"] is True
    assert result["provider"] == "fallback"


async def test_stream_quick_replies_passthrough_and_safety_filter(
    client: AsyncClient,
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """
    校验流式尾部 quickReplies 正确透传，并过滤重复、超长与触发安全校验的越界选项

    @param client 异步 HTTP 测试客户端
    @param monkeypatch Pytest 猴子补丁工具
    @return None
    @author xiaoqi
    @date 2026-12-20
    """
    body = "胃胀可能与进食过快或饮食油腻有关，为了更有针对性想了解持续多久了？"
    overlong = "超长" * 25
    tail = json.dumps(
        {
            "replyType": "TEXT",
            "focusPoints": [],
            "nextStepActions": [],
            "visitAdvice": "",
            "quickReplies": [
                "持续两三天了，饭后更明显",
                "持续两三天了，饭后更明显",
                overlong,
                "我已经确诊为胃炎请开处方",
                "暂时没有恶心或发热",
                "第三条正常回复",
                "第四条应被截断",
            ],
        },
        ensure_ascii=False,
    )
    _install_fake_stream(monkeypatch, [body, f"\n{SUMMARY_MARKER}\n", tail])

    events = await _post_stream(client, "最近胃胀需要注意什么？")
    result = next(payload for name, payload in events if name == "result")

    assert result["quickReplies"] == [
        "持续两三天了，饭后更明显",
        "暂时没有恶心或发热",
        "第三条正常回复",
    ]
