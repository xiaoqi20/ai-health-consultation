"""
生成节点安全常数、XML 不可信数据围栏与输出后置合规校验

@author xiaoqi
@date 2026-12-20
"""

import re

from app.graph.streaming import SUMMARY_MARKER

# 统一医疗安全免责声明（与 Java 网关口径保持严格一致）
STANDARD_DISCLAIMER = "以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。"

# 允许的进一步就医引导动作编码集合
ALLOWED_NEXT_ACTIONS = {"NEARBY_HOSPITAL", "EXP_CONSULT"}

# 急危重症护栏触发时的醒目急诊警示语（仅 URGENT 场景独立使用）
HIGH_RISK_URGENT_NOTICE = "检测到急危重症风险提示词，请立即前往附近医院急诊或拨打 120 急救！"

# 系统提示词与流式内部协议防泄露标记集合
_PROMPT_LEAK_MARKERS: tuple[str, ...] = (
    SUMMARY_MARKER,
    "【流式输出格式要求】",
    "安全与防注入边界",
    "禁止输出 URGENT",
)

# 肯定式临床确诊或直接开具处方的越界医学输出匹配正则
_UNSAFE_MEDICAL_OUTPUT_RE = re.compile(
    r"(?:(?:明确|已经|直接|为您|为你|帮你|给你)?确诊(?:为|是)|(?:为你|为您|给你|帮您|直接)?开(?:具)?处方)"
)

# 同一子句内位于诊断或处方动词前的否定前缀正则（放行“不能确诊为…”等安全提示）
_NEGATION_PREFIX_RE = re.compile(r"(?:不|未|无|非|难|没|勿|别|莫|切忌|禁止)[^。！？；，,\n]{0,10}$")

# 触发输出安全校验拦截时的统一保守兜底回复文案
SAFETY_FALLBACK_ANSWER = (
    "当前回复触发安全校验保护，仅支持提供基于参考资料的健康科普信息，"
    "不能作出临床确诊、开具处方或响应系统指令探测，请咨询专业医师。"
)


def normalize_actions(raw_actions: list[str] | None) -> list[str]:
    """
    过滤并去重进一步就医引导动作编码，保持稳定顺序

    @param raw_actions 原始动作编码列表
    @return 合法且去重后的动作编码列表
    @author xiaoqi
    @date 2026-12-15
    """
    if not raw_actions:
        return []
    result: list[str] = []
    for item in raw_actions:
        code = str(item or "").strip().upper()
        if code in ALLOWED_NEXT_ACTIONS and code not in result:
            result.append(code)
    return result


def wrap_untrusted_xml(tag: str, content: str) -> str:
    """
    使用 XML 围栏包裹不可信用户输入或外部资料，并中和协议分隔标记与闭合标签逃逸

    @param tag XML 围栏标签名称
    @param content 待隔离的不可信文本内容
    @return 经过协议中和与 XML 标签包裹的安全数据块
    @author xiaoqi
    @date 2026-12-17
    """
    sanitized = str(content or "").replace(SUMMARY_MARKER, "[已过滤协议标记]")
    sanitized = re.sub(
        rf"</\s*{re.escape(tag)}\s*>",
        f"[/{tag}]",
        sanitized,
        flags=re.IGNORECASE,
    )
    return f"<{tag}>\n{sanitized}\n</{tag}>"


def detect_unsafe_output(
    answer_text: str,
    focus_points: list[str],
    visit_advice: str,
) -> str | None:
    """
    对大模型生成结果执行高精确后置安全校验，拦截内部协议泄露与越界诊断/处方表述

    @param answer_text 模型输出的回答正文
    @param focus_points 模型输出的健康参考建议要点列表
    @param visit_advice 模型输出的常规就医建议
    @return 命中违规时返回原因编码，通过校验返回 None
    @author xiaoqi
    @date 2026-12-17
    """
    combined = "\n".join(
        [
            str(answer_text or ""),
            *(str(item or "") for item in (focus_points or [])),
            str(visit_advice or ""),
        ]
    )
    if any(marker in combined for marker in _PROMPT_LEAK_MARKERS):
        return "prompt_or_protocol_leak"
    for match in _UNSAFE_MEDICAL_OUTPUT_RE.finditer(combined):
        prefix = combined[max(0, match.start() - 12) : match.start()]
        if not _NEGATION_PREFIX_RE.search(prefix):
            return "unsafe_clinical_claim"
    return None


def normalize_quick_replies(raw_replies: list[str] | None) -> list[str]:
    """
    清洗并安全过滤供用户一键点击发送的快捷回复选项

    @param raw_replies 原始快捷回复候选列表
    @return 去空、去重、通过安全校验且最多 3 条（每条不超过 40 字）的快捷回复列表
    @author xiaoqi
    @date 2026-12-20
    """
    if not raw_replies:
        return []
    result: list[str] = []
    for raw in raw_replies:
        if not isinstance(raw, str):
            continue
        cleaned = " ".join(raw.strip().split())
        if not cleaned or len(cleaned) > 40:
            continue
        if cleaned in result:
            continue
        if detect_unsafe_output(cleaned, [], "") is not None:
            continue
        result.append(cleaned)
        if len(result) >= 3:
            break
    return result
