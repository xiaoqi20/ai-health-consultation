"""
AI 问诊语音流式与整段转写底层服务：支持离线 Mock 模拟演示与阿里云百炼 DashScope Realtime 双向流式识别，全程内存处理不落盘

@author xiaoqi
@date 2026-12-07
"""

import asyncio
import json
import struct
import time
import uuid
from typing import Any

from fastapi import HTTPException, WebSocket, WebSocketDisconnect, status
import websockets

from app.core.config import Settings
from app.core.logging import get_logger
from app.schemas.voice import VoiceStreamStartPayload, VoiceTranscribeResponse

# 模块日志记录器（禁止记录音频原文与转写全文）
logger = get_logger(__name__)

# 高频医疗术语同音纠错词典（降低口语与同音误识率）
MEDICAL_HOTWORD_CORRECTIONS: dict[str, str] = {
    "二甲双瓜": "二甲双胍",
    "二甲双刮": "二甲双胍",
    "阿斯匹林": "阿司匹林",
    "硝笨地平": "硝苯地平",
    "安氯地平": "氨氯地平",
    "糖化雪红蛋白": "糖化血红蛋白",
    "唐化血红蛋白": "糖化血红蛋白",
    "高雪压": "高血压",
    "舒章压": "舒张压",
    "收宿压": "收缩压",
    "胰岛数": "胰岛素",
    "头孢克肟": "头孢克肟",
    "奥美拉座": "奥美拉唑",
}

# 离线 Mock 模拟流式识别脚本（分段递进展示同句候选替换纠错与定稿效果）
_MOCK_SEGMENTS: tuple[tuple[str, ...], ...] = (
    ("最近", "最近空腹", "最近空腹血糖偏高，"),
    ("请问二甲双瓜", "请问二甲双胍", "请问二甲双胍需要调整剂量吗？"),
)

# 允许整段转写的音频扩展名集合
_ALLOWED_FORMATS = {"pcm", "wav", "mp3", "m4a", "aac", "webm"}


def apply_medical_hotword_correction(text: str) -> str:
    """
    对语音识别输出的文本应用常见医疗术语同音纠错

    @param text 原始识别文本
    @return 纠错后的医疗文本
    @author xiaoqi
    @date 2026-12-07
    """
    if not text:
        return ""
    corrected = text
    for wrong, right in MEDICAL_HOTWORD_CORRECTIONS.items():
        if wrong in corrected:
            corrected = corrected.replace(wrong, right)
    return corrected


class VoiceAsrService:
    """
    语音转写业务服务：统一承接流式 WebSocket 转写与整段音频兜底转写

    @param _settings 全局运行时配置
    @param _active_sessions 当前活跃流式/转写并发会话数
    @author xiaoqi
    @date 2026-12-07
    """

    def __init__(self, settings: Settings) -> None:
        self._settings = settings
        self._active_sessions = 0

    async def handle_stream(self, websocket: WebSocket) -> None:
        """
        处理来自 Java 代理的流式语音识别 WebSocket 会话（内存直转不落盘）

        @param websocket 已建立内部鉴权的 WebSocket 会话对象
        @author xiaoqi
        @date 2026-12-07
        """
        await websocket.accept()
        if self._active_sessions >= self._settings.asr_max_concurrency:
            await self._send_error(
                websocket,
                code="ASR_BUSY",
                message="当前语音识别并发已满，已切换整段识别",
                fallback="batch",
            )
            await websocket.close(code=1013, reason="ASR concurrency limit reached")
            return

        self._active_sessions += 1
        started_at = time.monotonic()
        try:
            # 1、接收首帧 start 控制报文并校验音频参数
            start_payload = await self._receive_start_payload(websocket)
            if start_payload is None:
                return

            # 2、根据 ASR 配置分发至离线 Mock 或云端 DashScope Realtime 流式引擎
            if self._settings.use_mock_asr:
                await self._run_mock_stream(websocket, start_payload)
            else:
                await self._run_dashscope_stream(websocket, start_payload)
        except WebSocketDisconnect:
            logger.info("流式语音客户端主动断开连接")
        except Exception as ex:
            logger.warning("流式语音识别异常: errType=%s", type(ex).__name__)
            await self._send_error(
                websocket,
                code="ASR_STREAM_ERROR",
                message="实时语音识别暂不可用，请重试或改用整段识别",
                fallback="batch",
            )
        finally:
            self._active_sessions = max(0, self._active_sessions - 1)
            elapsed_ms = int((time.monotonic() - started_at) * 1000)
            logger.info("流式语音识别会话结束: elapsedMs=%d mock=%s", elapsed_ms, self._settings.use_mock_asr)

    async def transcribe_batch(
        self,
        audio_bytes: bytes,
        filename: str | None = None,
        language: str = "zh",
    ) -> VoiceTranscribeResponse:
        """
        执行整段音频转文字（复用统一实时流式引擎一次喂入，支持离线 Mock 与云端识别）

        @param audio_bytes 音频二进制字节（仅驻留内存，不落盘）
        @param filename 原始文件名（用于推断音频封装格式）
        @param language 目标识别语言编码（默认 zh）
        @return 结构化转写响应（含 provider 与 degraded 显式标记）
        @author xiaoqi
        @date 2026-12-07
        """
        if not audio_bytes:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="音频内容不能为空",
            )

        started_at = time.monotonic()
        logger.info("收到整段语音转写请求: bytes=%d mock=%s", len(audio_bytes), self._settings.use_mock_asr)

        if self._settings.use_mock_asr:
            text = apply_medical_hotword_correction("最近空腹血糖偏高，请问二甲双胍需要调整剂量吗？")
            return VoiceTranscribeResponse(
                text=text,
                language=language or "zh",
                provider="mock",
                degraded=True,
            )

        if self._active_sessions >= self._settings.asr_max_concurrency:
            raise HTTPException(
                status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
                detail="语音识别服务繁忙，请稍后重试",
            )

        self._active_sessions += 1
        try:
            audio_format, sample_rate, stream_bytes = self._prepare_audio_for_dashscope(audio_bytes, filename)
            text = await self._transcribe_via_dashscope_once(
                audio_bytes=stream_bytes,
                audio_format=audio_format,
                sample_rate=sample_rate,
            )
            elapsed_ms = int((time.monotonic() - started_at) * 1000)
            logger.info("整段云端语音转写完成: elapsedMs=%d", elapsed_ms)
            return VoiceTranscribeResponse(
                text=apply_medical_hotword_correction(text),
                language=language or "zh",
                provider="dashscope_realtime",
                degraded=False,
            )
        except HTTPException:
            raise
        except Exception as ex:
            logger.warning("整段云端语音转写失败: errType=%s", type(ex).__name__)
            raise HTTPException(
                status_code=status.HTTP_502_BAD_GATEWAY,
                detail="云端语音识别服务暂不可用，请重试或改用文字输入",
            ) from ex
        finally:
            self._active_sessions = max(0, self._active_sessions - 1)

    async def _receive_start_payload(self, websocket: WebSocket) -> VoiceStreamStartPayload | None:
        """
        读取并校验流式会话首帧 start 控制指令
        """
        try:
            message = await asyncio.wait_for(websocket.receive(), timeout=5.0)
        except TimeoutError:
            await self._send_error(websocket, "ASR_START_TIMEOUT", "等待开始指令超时", fallback="batch")
            await websocket.close(code=1008, reason="Start frame timeout")
            return None

        text_data = message.get("text")
        if not text_data:
            await self._send_error(websocket, "ASR_INVALID_START", "首帧必须为 start 控制报文", fallback="batch")
            await websocket.close(code=1008, reason="Invalid start frame")
            return None

        try:
            payload = VoiceStreamStartPayload.model_validate_json(text_data)
        except Exception:
            await self._send_error(websocket, "ASR_INVALID_START", "start 控制报文格式非法", fallback="batch")
            await websocket.close(code=1008, reason="Invalid start payload")
            return None

        if payload.type.strip().lower() != "start":
            await self._send_error(websocket, "ASR_INVALID_START", "首帧类型必须为 start", fallback="batch")
            await websocket.close(code=1008, reason="Expected start")
            return None
        return payload

    async def _run_mock_stream(self, websocket: WebSocket, start_payload: VoiceStreamStartPayload) -> None:
        """
        离线 Mock 流式演示引擎：随音频帧推进推送同句实时纠错 partial 与句定稿 final 事件
        """
        _ = start_payload
        await self._send_json(websocket, {"type": "ready", "provider": "mock", "degraded": True})

        chunk_count = 0
        finalized_parts: list[str] = []
        current_partial = ""
        current_segment_id = 1
        cancelled = False

        while True:
            try:
                message = await asyncio.wait_for(websocket.receive(), timeout=15.0)
            except TimeoutError:
                await self._send_error(websocket, "ASR_IDLE_TIMEOUT", "语音会话空闲超时", fallback="")
                await websocket.close(code=1000, reason="Idle timeout")
                return

            if message.get("type") == "websocket.disconnect":
                break

            binary_data = message.get("bytes")
            if binary_data is not None:
                chunk_count += 1
                # 按音频帧序号渐进推进第 1 句与第 2 句的实时识别与纠错效果
                if chunk_count == 1:
                    current_partial = apply_medical_hotword_correction(_MOCK_SEGMENTS[0][0])
                    await self._send_json(
                        websocket,
                        {"type": "partial", "segmentId": 1, "text": current_partial},
                    )
                elif chunk_count == 2:
                    current_partial = apply_medical_hotword_correction(_MOCK_SEGMENTS[0][1])
                    await self._send_json(
                        websocket,
                        {"type": "partial", "segmentId": 1, "text": current_partial},
                    )
                elif chunk_count == 3:
                    final_text = apply_medical_hotword_correction(_MOCK_SEGMENTS[0][2])
                    finalized_parts.append(final_text)
                    current_partial = ""
                    current_segment_id = 2
                    await self._send_json(
                        websocket,
                        {"type": "final", "segmentId": 1, "text": final_text},
                    )
                elif chunk_count == 4:
                    # 先推送含“二甲双瓜”的候选，下一帧触发实时纠错替换为“二甲双胍”
                    current_partial = _MOCK_SEGMENTS[1][0]
                    await self._send_json(
                        websocket,
                        {"type": "partial", "segmentId": 2, "text": current_partial},
                    )
                elif chunk_count == 5:
                    current_partial = apply_medical_hotword_correction(_MOCK_SEGMENTS[1][1])
                    await self._send_json(
                        websocket,
                        {"type": "partial", "segmentId": 2, "text": current_partial},
                    )
                elif chunk_count == 6:
                    final_text = apply_medical_hotword_correction(_MOCK_SEGMENTS[1][2])
                    finalized_parts.append(final_text)
                    current_partial = ""
                    current_segment_id = 3
                    await self._send_json(
                        websocket,
                        {"type": "final", "segmentId": 2, "text": final_text},
                    )
                continue

            text_data = message.get("text")
            if text_data:
                action = self._parse_control_action(text_data)
                if action == "cancel":
                    cancelled = True
                    break
                if action == "stop":
                    break

        if cancelled:
            await websocket.close(code=1000, reason="Cancelled by client")
            return

        # 尾部尚未定稿的候选文本，停止时自动纠错并定稿收尾
        if current_partial:
            tail_final = apply_medical_hotword_correction(current_partial)
            finalized_parts.append(tail_final)
            await self._send_json(
                websocket,
                {"type": "final", "segmentId": current_segment_id, "text": tail_final},
            )

        full_text = apply_medical_hotword_correction("".join(finalized_parts))
        await self._send_json(
            websocket,
            {"type": "done", "text": full_text, "provider": "mock", "degraded": True},
        )
        await websocket.close(code=1000, reason="Completed")

    async def _run_dashscope_stream(self, websocket: WebSocket, start_payload: VoiceStreamStartPayload) -> None:
        """
        桥接百炼 DashScope Realtime 流式 WebSocket 会话（异常绝不静默伪造 mock 文本）
        """
        task_id = str(uuid.uuid4())
        headers = {"Authorization": f"Bearer {self._settings.asr_api_key.strip()}"}

        async with websockets.connect(
            self._settings.effective_asr_ws_url,
            additional_headers=headers,
            open_timeout=5.0,
        ) as upstream_ws:
            # 1、发送 run-task 初始化远端实时语音识别任务
            run_task_msg = self._build_dashscope_run_task(
                task_id=task_id,
                audio_format=start_payload.format,
                sample_rate=start_payload.sample_rate,
            )
            await upstream_ws.send(json.dumps(run_task_msg))

            # 2、等待上游 task-started 事件后再通知客户端 ready
            await self._await_dashscope_task_started(upstream_ws)
            await self._send_json(
                websocket,
                {"type": "ready", "provider": "dashscope_realtime", "degraded": False},
            )

            cancelled = False
            finalized_parts: list[str] = []
            segment_id = 1

            async def forward_client_to_upstream() -> None:
                nonlocal cancelled
                while True:
                    msg = await asyncio.wait_for(websocket.receive(), timeout=15.0)
                    if msg.get("type") == "websocket.disconnect":
                        await upstream_ws.send(json.dumps(self._build_dashscope_finish_task(task_id)))
                        return
                    binary_chunk = msg.get("bytes")
                    if binary_chunk is not None:
                        await upstream_ws.send(binary_chunk)
                        continue
                    text_msg = msg.get("text")
                    if text_msg:
                        action = self._parse_control_action(text_msg)
                        if action == "cancel":
                            cancelled = True
                            await upstream_ws.close()
                            return
                        if action == "stop":
                            await upstream_ws.send(json.dumps(self._build_dashscope_finish_task(task_id)))
                            return

            async def forward_upstream_to_client() -> None:
                nonlocal segment_id
                async for raw_frame in upstream_ws:
                    if isinstance(raw_frame, bytes):
                        continue
                    event_data = json.loads(raw_frame)
                    header = event_data.get("header", {})
                    event_name = header.get("event", "")
                    if event_name == "result-generated":
                        sentence = event_data.get("payload", {}).get("output", {}).get("sentence", {})
                        raw_text = str(sentence.get("text") or "")
                        sentence_end = bool(sentence.get("sentence_end"))
                        corrected = apply_medical_hotword_correction(raw_text)
                        if not corrected:
                            continue
                        if sentence_end:
                            finalized_parts.append(corrected)
                            await self._send_json(
                                websocket,
                                {"type": "final", "segmentId": segment_id, "text": corrected},
                            )
                            segment_id += 1
                        else:
                            await self._send_json(
                                websocket,
                                {"type": "partial", "segmentId": segment_id, "text": corrected},
                            )
                    elif event_name == "task-finished":
                        if not cancelled:
                            await self._send_json(
                                websocket,
                                {
                                    "type": "done",
                                    "text": apply_medical_hotword_correction("".join(finalized_parts)),
                                    "provider": "dashscope_realtime",
                                    "degraded": False,
                                },
                            )
                        return
                    elif event_name == "task-failed":
                        if not cancelled:
                            await self._send_error(
                                websocket,
                                code="ASR_UPSTREAM_FAILED",
                                message="云端实时识别任务失败，已切换整段识别",
                                fallback="batch",
                            )
                        return

            await asyncio.gather(forward_client_to_upstream(), forward_upstream_to_client())
            await websocket.close(code=1000, reason="Completed")

    async def _transcribe_via_dashscope_once(
        self,
        audio_bytes: bytes,
        audio_format: str,
        sample_rate: int,
    ) -> str:
        """
        将整段内存音频按固定分片喂入 DashScope Realtime 会话并等待最终识别文本汇总
        """
        task_id = str(uuid.uuid4())
        headers = {"Authorization": f"Bearer {self._settings.asr_api_key.strip()}"}

        async with websockets.connect(
            self._settings.effective_asr_ws_url,
            additional_headers=headers,
            open_timeout=5.0,
        ) as upstream_ws:
            await upstream_ws.send(
                json.dumps(
                    self._build_dashscope_run_task(
                        task_id=task_id,
                        audio_format=audio_format,
                        sample_rate=sample_rate,
                    )
                )
            )
            await self._await_dashscope_task_started(upstream_ws)

            chunk_size = 3200
            for offset in range(0, len(audio_bytes), chunk_size):
                await upstream_ws.send(audio_bytes[offset : offset + chunk_size])
                await asyncio.sleep(0.01)

            await upstream_ws.send(json.dumps(self._build_dashscope_finish_task(task_id)))

            finalized_parts: list[str] = []
            last_partial = ""
            async for raw_frame in upstream_ws:
                if isinstance(raw_frame, bytes):
                    continue
                event_data = json.loads(raw_frame)
                event_name = event_data.get("header", {}).get("event", "")
                if event_name == "result-generated":
                    sentence = event_data.get("payload", {}).get("output", {}).get("sentence", {})
                    raw_text = str(sentence.get("text") or "")
                    if sentence.get("sentence_end"):
                        if raw_text:
                            finalized_parts.append(raw_text)
                        last_partial = ""
                    elif raw_text:
                        last_partial = raw_text
                elif event_name == "task-finished":
                    break
                elif event_name == "task-failed":
                    raise RuntimeError("DashScope 整段识别任务返回失败")

            if not finalized_parts and last_partial:
                finalized_parts.append(last_partial)
            return "".join(finalized_parts)

    async def _await_dashscope_task_started(self, upstream_ws: Any) -> None:
        while True:
            raw = await asyncio.wait_for(upstream_ws.recv(), timeout=5.0)
            if isinstance(raw, bytes):
                continue
            data = json.loads(raw)
            event_name = data.get("header", {}).get("event", "")
            if event_name == "task-started":
                return
            if event_name == "task-failed":
                raise RuntimeError("DashScope 任务启动失败")

    def _build_dashscope_run_task(self, task_id: str, audio_format: str, sample_rate: int) -> dict[str, Any]:
        parameters: dict[str, Any] = {
            "format": audio_format,
            "sample_rate": sample_rate,
        }
        vocabulary_id = self._settings.asr_vocabulary_id.strip()
        if vocabulary_id:
            parameters["vocabulary_id"] = vocabulary_id
        return {
            "header": {
                "action": "run-task",
                "task_id": task_id,
                "streaming": "duplex",
            },
            "payload": {
                "task_group": "audio",
                "task": "asr",
                "function": "recognition",
                "model": self._settings.asr_model,
                "parameters": parameters,
                "input": {},
            },
        }

    @staticmethod
    def _build_dashscope_finish_task(task_id: str) -> dict[str, Any]:
        return {
            "header": {
                "action": "finish-task",
                "task_id": task_id,
                "streaming": "duplex",
            },
            "payload": {
                "input": {},
            },
        }

    @staticmethod
    def _prepare_audio_for_dashscope(audio_bytes: bytes, filename: str | None) -> tuple[str, int, bytes]:
        """
        从内存音频头提取封装格式、采样率与纯音频荷载
        """
        ext = "wav"
        if filename and "." in filename:
            candidate = filename.rsplit(".", 1)[-1].strip().lower()
            if candidate in _ALLOWED_FORMATS:
                ext = candidate

        if len(audio_bytes) >= 44 and audio_bytes[:4] == b"RIFF" and audio_bytes[8:12] == b"WAVE":
            # 解析标准 WAV fmt 与 data chunk，剥离头部转以 pcm 流推送
            sample_rate = 16000
            offset = 12
            while offset + 8 <= len(audio_bytes):
                chunk_id = audio_bytes[offset : offset + 4]
                chunk_size = struct.unpack_from("<I", audio_bytes, offset + 4)[0]
                data_start = offset + 8
                data_end = min(len(audio_bytes), data_start + chunk_size)
                if chunk_id == b"fmt " and chunk_size >= 16 and data_start + 12 <= len(audio_bytes):
                    sample_rate = struct.unpack_from("<I", audio_bytes, data_start + 4)[0]
                elif chunk_id == b"data":
                    return "pcm", sample_rate, audio_bytes[data_start:data_end]
                offset = data_start + chunk_size + (chunk_size % 2)
            return "pcm", sample_rate, audio_bytes[44:]

        return ext, 16000, audio_bytes

    @staticmethod
    def _parse_control_action(text_data: str) -> str:
        try:
            payload = json.loads(text_data)
            if isinstance(payload, dict):
                return str(payload.get("type") or "").strip().lower()
        except Exception:
            pass
        return ""

    @staticmethod
    async def _send_json(websocket: WebSocket, payload: dict[str, Any]) -> None:
        await websocket.send_text(json.dumps(payload, ensure_ascii=False))

    async def _send_error(self, websocket: WebSocket, code: str, message: str, fallback: str) -> None:
        try:
            await self._send_json(
                websocket,
                {
                    "type": "error",
                    "code": code,
                    "message": message,
                    "fallback": fallback,
                },
            )
        except Exception:
            pass
