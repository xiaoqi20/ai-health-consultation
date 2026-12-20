"""
流式问诊阶段事件与正文-尾部元数据解析工具

@author xiaoqi
@date 2026-12-16
"""

import json
import re
from collections.abc import Mapping
from typing import Any, Literal

from langgraph.config import get_stream_writer
from pydantic import Field

from app.schemas.common import CamelModel

# 流式阶段编码与固定中文文案（与用户端契约 §2.4.1 严格一致）
STAGE_LABELS: dict[str, str] = {
    "understanding": "正在理解您的问题…",
    "reading_docs": "正在读取您提供的资料…",
    "retrieving": "正在查阅相关健康资料…",
    "generating": "正在整理回答…",
}

# 正文与尾部结构化元数据之间的固定分隔标记
SUMMARY_MARKER = "<<<SUMMARY_JSON>>>"

# 尾部元数据最大字符数（8 KiB），超限按异常处理
MAX_TAIL_CHARS = 8 * 1024

# 单句缓冲上限，避免模型长时间不输出句末标点导致展示停滞
MAX_SENTENCE_BUFFER = 400

# 判定为可放行的完整句子边界（换行不作为放行边界，避免尾部裸 JSON 被提前展示）
_SENTENCE_ENDINGS = "。！？!?；;…"

# 疑似裸 JSON 元数据的关键字段名（用于隔离未按协议输出元数据的片段）
_BARE_METADATA_KEYS = (
    "replyType",
    "reply_type",
    "answerText",
    "answer_text",
    "focusPoints",
    "focus_points",
    "quickReplies",
    "quick_replies",
)

# 匹配尾部代码围栏内 JSON 对象的正则
_TAIL_FENCE_RE = re.compile(r"```(?:json)?\s*(\{.*?\})\s*```\s*$", re.DOTALL)

# 流式生成提示词追加的尾部协议说明
STREAM_TAIL_INSTRUCTION = (
    "\n\n【流式输出格式要求】\n"
    "1. 请先直接输出可独立阅读的健康参考正文（面向移动端，200~350 字），正文脱离下方元数据也能读懂；\n"
    "2. 正文结束后另起一行输出固定分隔标记 <<<SUMMARY_JSON>>>，再另起一行输出一行紧凑 JSON，"
    '例如 {"replyType":"TEXT","focusPoints":[],"nextStepActions":[],"visitAdvice":"","quickReplies":["最近三天开始，饭后更明显","暂时没有发热或恶心"]}；\n'
    "3. JSON 仅允许包含 replyType、focusPoints、nextStepActions、visitAdvice、quickReplies 五个字段，"
    "replyType 仅限 TEXT / CLARIFICATION / ANALYSIS，禁止输出 URGENT；\n"
    "4. quickReplies 仅在正文包含追问或存在自然延展方向时给出 2~3 条用户第一人称、可直接点击发送的短句（每条不超过 28 字），寒暄或无需追问时留空 []；\n"
    "5. 正文中不得出现该分隔标记、JSON 或代码围栏。"
)


class StreamTailMeta(CamelModel):
    """
    流式正文尾部结构化元数据（仅表达回复意图，不承载正文）

    @param reply_type 单次回复类型（TEXT / CLARIFICATION / ANALYSIS，禁止 URGENT）
    @param focus_points 建议重点关注方向列表（仅 ANALYSIS 时有效）
    @param next_step_actions 候选进一步就医动作编码列表（由服务端剔除无效项）
    @param visit_advice 常规按需就医建议（非紧急红色警示）
    @param quick_replies 供患者一键直接回复的快捷选项列表（最多 3 条）
    @author xiaoqi
    @date 2026-12-16
    """

    reply_type: Literal["TEXT", "CLARIFICATION", "ANALYSIS"] = Field(
        default="TEXT",
        description="单次回复类型：TEXT / CLARIFICATION / ANALYSIS",
    )
    focus_points: list[str] = Field(default_factory=list, description="建议重点关注方向列表")
    next_step_actions: list[str] = Field(default_factory=list, description="候选进一步就医动作编码")
    visit_advice: str = Field(default="", description="常规按需就医建议")
    quick_replies: list[str] = Field(
        default_factory=list,
        description="供患者一键直接回复的快捷选项列表（最多 3 条）",
    )


class StreamGenerationError(Exception):
    """
    正文已发出后上游断流或安全校验失败（对外终止，不拼接替代回答）

    @param message 面向下游的简短失败说明
    @param code 失败类别编码
    @param retryable 是否允许显式重试
    @author xiaoqi
    @date 2026-12-16
    """

    def __init__(self, message: str, code: str = "RESULT_INCOMPLETE", retryable: bool = True) -> None:
        """
        构造流式终止异常

        @param message 面向下游的简短失败说明
        @param code 失败类别编码
        @param retryable 是否允许显式重试
        @author xiaoqi
        @date 2026-12-16
        """
        super().__init__(message)
        self.code = code
        self.retryable = retryable


def emit_stage(state: Mapping[str, Any], stage: str) -> None:
    """
    仅在流式请求上下文中向客户端报告真实发生的处理阶段

    @param state 当前问诊图状态字典（含 streaming 标记）
    @param stage 阶段编码（必须在白名单内）
    @author xiaoqi
    @date 2026-12-16
    """
    if not state.get("streaming"):
        return
    label = STAGE_LABELS.get(stage)
    if not label:
        return
    get_stream_writer()({"type": "stage", "stage": stage, "label": label})


def emit_delta(state: Mapping[str, Any], content: str) -> None:
    """
    向流式客户端发送本次新增的可展示正文片段

    @param state 当前问诊图状态字典（含 streaming 标记）
    @param content 本次新增的可展示正文
    @author xiaoqi
    @date 2026-12-16
    """
    if not state.get("streaming") or not content:
        return
    get_stream_writer()({"type": "delta", "content": content})


def _longest_marker_prefix(text: str) -> str:
    """
    提取文本末尾可能构成分隔标记前缀的最长后缀，避免跨块截断标记被当作正文推送

    @param text 待检查文本
    @return 分隔标记前缀后缀（无命中时为空串）
    @author xiaoqi
    @date 2026-12-16
    """
    limit = min(len(text), len(SUMMARY_MARKER) - 1)
    for size in range(limit, 0, -1):
        suffix = text[-size:]
        if SUMMARY_MARKER.startswith(suffix):
            return suffix
    return ""


def _split_complete_sentences(buffer: str) -> tuple[list[str], str]:
    """
    按句末标点切出可审核的完整句子，未完结部分继续缓冲

    @param buffer 待切分缓冲文本
    @return (可放行的完整句片段列表, 剩余未完结缓冲)
    @author xiaoqi
    @date 2026-12-16
    """
    cut = -1
    for index in range(len(buffer) - 1, -1, -1):
        if buffer[index] in _SENTENCE_ENDINGS:
            cut = index
            break
    if cut < 0:
        return [], buffer
    return [buffer[: cut + 1]], buffer[cut + 1 :]


def _has_metadata_shape(payload: Any) -> bool:
    """
    判断解析出的 JSON 对象是否疑似本轮回复的尾部元数据

    @param payload 已解析的 JSON 对象
    @return True 表示包含回复元数据关键字段
    @author xiaoqi
    @date 2026-12-16
    """
    return isinstance(payload, dict) and any(key in payload for key in _BARE_METADATA_KEYS)


def _strip_bare_metadata(text: str) -> tuple[str, bool]:
    """
    隔离未按协议输出、缺少分隔标记的尾部裸 JSON 元数据片段

    @param text 尚未展示的正文尾部文本
    @return (剔除元数据后的正文, 是否发现裸元数据)
    @author xiaoqi
    @date 2026-12-16
    """
    candidate = text.rstrip()
    if not candidate:
        return text, False

    # 1、优先处理代码围栏包裹的尾部 JSON
    fence_match = _TAIL_FENCE_RE.search(candidate)
    if fence_match:
        try:
            payload = json.loads(fence_match.group(1))
        except Exception:
            payload = None
        if _has_metadata_shape(payload):
            return candidate[: fence_match.start()], True

    # 2、处理直接以 JSON 对象结尾的裸元数据
    if not candidate.endswith("}"):
        return text, False
    for start in range(len(candidate) - 1, -1, -1):
        if candidate[start] != "{":
            continue
        try:
            payload = json.loads(candidate[start:])
        except Exception:
            continue
        if _has_metadata_shape(payload):
            return candidate[:start], True
    return text, False


def _parse_tail_meta(tail_text: str) -> StreamTailMeta | None:
    """
    从分隔标记后的尾部文本中解析并校验结构化元数据

    @param tail_text 分隔标记后的尾部文本（可含代码围栏与多余空白）
    @return 校验通过的元数据模型，非法时返回 None
    @author xiaoqi
    @date 2026-12-16
    """
    fence_match = _TAIL_FENCE_RE.search(tail_text.strip())
    candidate = fence_match.group(1) if fence_match else tail_text.strip()
    if not candidate:
        return None
    try:
        payload = json.loads(candidate)
    except Exception:
        return None
    try:
        return StreamTailMeta.model_validate(payload)
    except Exception:
        return None


class TailStreamParser:
    """
    流式正文与尾部元数据解析器：按完整句子放行正文，隔离元数据并限制缓冲

    @author xiaoqi
    @date 2026-12-16
    """

    def __init__(self) -> None:
        """
        初始化解析器内部缓冲

        @author xiaoqi
        @date 2026-12-16
        """
        self._released: list[str] = []
        self._sentence_buf = ""
        self._hold = ""
        self._tail: str | None = None
        self._tail_overflow = False

    def feed(self, chunk: str) -> list[str]:
        """
        消费模型增量文本，返回本次可安全展示的完整句子片段

        @param chunk 模型增量文本
        @return 本次可展示的正文片段列表
        @author xiaoqi
        @date 2026-12-16
        """
        if not chunk:
            return []
        if self._tail is not None:
            self._append_tail(chunk)
            return []

        # 1、重组尚未放行的缓冲与新增量，优先识别完整分隔标记
        data = f"{self._sentence_buf}{self._hold}{chunk}"
        self._sentence_buf = ""
        self._hold = ""
        marker_index = data.find(SUMMARY_MARKER)
        if marker_index >= 0:
            body_segment = data[:marker_index].rstrip("\r\n")
            self._tail = ""
            self._append_tail(data[marker_index + len(SUMMARY_MARKER) :])
            if body_segment:
                self._released.append(body_segment)
                return [body_segment]
            return []

        # 2、暂存可能构成标记前缀的末尾后缀，其余稳定文本按完整句子放行
        hold = _longest_marker_prefix(data)
        stable = data[: len(data) - len(hold)] if hold else data
        self._hold = hold
        self._sentence_buf = stable
        pieces, self._sentence_buf = _split_complete_sentences(self._sentence_buf)
        if not pieces and len(self._sentence_buf) >= MAX_SENTENCE_BUFFER:
            pieces = [self._sentence_buf]
            self._sentence_buf = ""
        self._released.extend(pieces)
        return pieces

    def finish(self) -> tuple[list[str], str, StreamTailMeta | None, bool]:
        """
        结束流式消费，冲刷剩余正文并校验尾部元数据

        @return (最后可展示的正文片段列表, 完整正文, 尾部元数据或 None, 是否发生尾部降级)
        @author xiaoqi
        @date 2026-12-16
        """
        pieces: list[str] = []
        tail_degraded = False
        meta: StreamTailMeta | None = None

        if self._tail is None:
            # 1、缺失分隔标记：隔离疑似裸 JSON 后保留正文，并标记尾部降级
            remainder = f"{self._sentence_buf}{self._hold}"
            self._sentence_buf = ""
            self._hold = ""
            body_remainder, stripped = _strip_bare_metadata(remainder)
            tail_degraded = True
            if stripped:
                tail_degraded = True
            if body_remainder:
                self._released.append(body_remainder)
                pieces.append(body_remainder)
        else:
            # 2、存在分隔标记：冲刷剩余正文后校验尾部元数据
            if self._sentence_buf:
                self._released.append(self._sentence_buf)
                pieces.append(self._sentence_buf)
                self._sentence_buf = ""
            if self._hold:
                self._released.append(self._hold)
                pieces.append(self._hold)
                self._hold = ""
            if self._tail_overflow:
                tail_degraded = True
            else:
                meta = _parse_tail_meta(self._tail)
                tail_degraded = meta is None

        return pieces, "".join(self._released), meta, tail_degraded

    def _append_tail(self, text: str) -> None:
        """
        追加尾部文本并限制最大长度，超限后不再累积

        @param text 新增尾部文本
        @author xiaoqi
        @date 2026-12-16
        """
        if not text or self._tail is None or self._tail_overflow:
            return
        if len(self._tail) + len(text) > MAX_TAIL_CHARS:
            self._tail_overflow = True
            return
        self._tail += text
