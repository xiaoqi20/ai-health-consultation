"""
AI 语音流式与整段转写路由及医疗热词纠错自动化测试

@author xiaoqi
@date 2026-12-07
"""

import json
import struct

import pytest
from starlette.testclient import TestClient
from starlette.websockets import WebSocketDisconnect

from app.core.config import Settings, get_settings
from app.core.security import INTERNAL_TOKEN_HEADER
from app.main import create_app
from app.services.voice_asr import apply_medical_hotword_correction
from tests.conftest import TEST_INTERNAL_TOKEN


def _build_minimal_wav(duration_bytes: int = 3200) -> bytes:
    """
    构造内存最小合法 WAV 音频字节，用于验证整段转写接口（全程不落盘）
    """
    pcm = b"\x00\x00" * (duration_bytes // 2)
    header = struct.pack(
        "<4sI4s4sIHHIIHH4sI",
        b"RIFF",
        36 + len(pcm),
        b"WAVE",
        b"fmt ",
        16,
        1,
        1,
        16000,
        32000,
        2,
        16,
        b"data",
        len(pcm),
    )
    return header + pcm


def test_medical_hotword_correction_and_asr_decoupling() -> None:
    """
    验证医疗热词同音纠错规则，以及 ASR 配置与 LLM 配置完全解耦
    """
    assert apply_medical_hotword_correction("医生，二甲双瓜和阿斯匹林能一起吃吗？") == "医生，二甲双胍和阿司匹林能一起吃吗？"

    # 即使配置了大模型供应商和密钥，未配置 ASR 密钥时仍必须走离线 mock ASR
    settings = Settings(
        ai_provider="openai",
        llm_api_key="sk-llm-only",
        asr_provider="mock",
        asr_api_key="",
    )
    assert settings.use_mock_asr is True

    settings_no_key = Settings(
        ai_provider="openai",
        llm_api_key="sk-llm-only",
        asr_provider="dashscope_realtime",
        asr_api_key="",
    )
    assert settings_no_key.use_mock_asr is True


@pytest.mark.asyncio
async def test_batch_transcribe_requires_token_and_returns_mock_result(client) -> None:
    """
    验证整段语音转写接口的内部令牌鉴权及 Mock 医疗热词返回
    """
    wav_bytes = _build_minimal_wav()

    no_token_resp = await client.post(
        "/internal/ai/transcribe",
        files={"file": ("voice.wav", wav_bytes, "audio/wav")},
        data={"language": "zh"},
    )
    assert no_token_resp.status_code == 401

    ok_resp = await client.post(
        "/internal/ai/transcribe",
        headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
        files={"file": ("voice.wav", wav_bytes, "audio/wav")},
        data={"language": "zh"},
    )
    assert ok_resp.status_code == 200
    body = ok_resp.json()
    assert body["provider"] == "mock"
    assert body["degraded"] is True
    assert "二甲双胍" in body["text"]


def test_stream_transcribe_lifecycle_and_security(monkeypatch: pytest.MonkeyPatch) -> None:
    """
    验证流式语音 WebSocket 的 X-Internal-Token 鉴权、partial 实时纠错、final 定稿与 cancel 中止
    """
    monkeypatch.setenv("AI_PROVIDER", "mock")
    monkeypatch.setenv("ASR_PROVIDER", "mock")
    monkeypatch.setenv("AI_INTERNAL_TOKEN", TEST_INTERNAL_TOKEN)
    get_settings.cache_clear()
    app = create_app()

    with TestClient(app) as sync_client:
        # 1、无内部令牌连接应被拒绝关闭
        with pytest.raises(WebSocketDisconnect) as exc_info:
            with sync_client.websocket_connect("/internal/ai/transcribe/stream"):
                pass
        assert exc_info.value.code == 1008

        # 2、正常流式会话：start -> PCM 二进制帧 -> partial 替换纠错 -> final -> stop -> done
        with sync_client.websocket_connect(
            "/internal/ai/transcribe/stream",
            headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
        ) as ws:
            ws.send_text(json.dumps({"type": "start", "format": "pcm", "sampleRate": 16000, "channels": 1}))
            ready_evt = json.loads(ws.receive_text())
            assert ready_evt["type"] == "ready"
            assert ready_evt["degraded"] is True

            pcm_frame = b"\x01\x00" * 1600
            events: list[dict] = []
            for _ in range(6):
                ws.send_bytes(pcm_frame)
                events.append(json.loads(ws.receive_text()))

            ws.send_text(json.dumps({"type": "stop"}))
            done_evt = json.loads(ws.receive_text())
            assert done_evt["type"] == "done"
            assert done_evt["provider"] == "mock"
            assert done_evt["degraded"] is True
            assert "二甲双胍" in done_evt["text"]

            # 验证第 2 句确实经历了“二甲双瓜”候选 -> “二甲双胍”实时纠错替换
            partial_seg2 = [e["text"] for e in events if e["type"] == "partial" and e["segmentId"] == 2]
            assert any("二甲双瓜" in t for t in partial_seg2)
            assert any("二甲双胍" in t for t in partial_seg2)

        # 3、cancel 控制帧应立即中止，不输出 done 事件
        with sync_client.websocket_connect(
            "/internal/ai/transcribe/stream",
            headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
        ) as ws:
            ws.send_text(json.dumps({"type": "start", "format": "pcm", "sampleRate": 16000, "channels": 1}))
            assert json.loads(ws.receive_text())["type"] == "ready"
            ws.send_bytes(b"\x01\x00" * 1600)
            assert json.loads(ws.receive_text())["type"] == "partial"
            ws.send_text(json.dumps({"type": "cancel"}))
            with pytest.raises(WebSocketDisconnect):
                ws.receive_text()

    get_settings.cache_clear()


def test_stream_concurrency_limit(monkeypatch: pytest.MonkeyPatch) -> None:
    """
    验证流式语音并发上限触发时返回 ASR_BUSY 错误并建议降级整段识别
    """
    monkeypatch.setenv("AI_PROVIDER", "mock")
    monkeypatch.setenv("ASR_PROVIDER", "mock")
    monkeypatch.setenv("ASR_MAX_CONCURRENCY", "1")
    monkeypatch.setenv("AI_INTERNAL_TOKEN", TEST_INTERNAL_TOKEN)
    get_settings.cache_clear()
    app = create_app()

    with TestClient(app) as sync_client:
        with sync_client.websocket_connect(
            "/internal/ai/transcribe/stream",
            headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
        ) as ws1:
            ws1.send_text(json.dumps({"type": "start", "format": "pcm", "sampleRate": 16000, "channels": 1}))
            assert json.loads(ws1.receive_text())["type"] == "ready"

            with sync_client.websocket_connect(
                "/internal/ai/transcribe/stream",
                headers={INTERNAL_TOKEN_HEADER: TEST_INTERNAL_TOKEN},
            ) as ws2:
                err_evt = json.loads(ws2.receive_text())
                assert err_evt["type"] == "error"
                assert err_evt["code"] == "ASR_BUSY"
                assert err_evt["fallback"] == "batch"

    get_settings.cache_clear()
