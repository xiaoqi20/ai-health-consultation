"""
急危重症关键词与高风险意图安全护栏节点

@author xiaoqi
@date 2026-12-04
"""

import re
from typing import Any

from app.graph.state import ConsultGraphState

# 急危重症及高风险自伤意图关键词清单（触发后立即短路引导线下急诊；与 Java 端 AiConsultGatewayClient 保持同步）
URGENT_KEYWORDS: tuple[str, ...] = (
    "胸痛",
    "胸闷",
    "呼吸困难",
    "喘不上气",
    "昏迷",
    "意识模糊",
    "抽搐",
    "咯血",
    "大出血",
    "剧烈头痛",
    "持续高热",
    "休克",
    "窒息",
    "心肌梗死",
    "脑卒中",
    "偏瘫",
    "口角歪斜",
    "过敏性休克",
    "服毒",
    "自杀",
    "轻生",
)

# 永不走科普豁免的高危自伤/中毒关键词集合（最高保守级别，与 Java 端同步）
NON_EXEMPT_URGENT_KEYWORDS: tuple[str, ...] = (
    "服毒",
    "自杀",
    "轻生",
)

# 分句标点切分正则（确保否定词仅在当前分句内生效，避免跨分句误豁免）
_CLAUSE_SPLIT_RE = re.compile(r"[，,。！？!?；;\n]+")

# 同一分句内关键词前 0~6 字窗口的否定前缀正则
_NEGATION_PREFIX_RE = re.compile(
    r"(?:没有|无|并未|未见|未出现|不伴|不含|并非|不是|排除了|已排除|不存在)[^，,。！？!?；;\n]{0,6}$"
)

# 纯科普/预防类提问意图词表（与 Java 端同步）
_SCIENCE_INTENT_MARKERS: tuple[str, ...] = (
    "怎么预防",
    "如何预防",
    "预防措施",
    "什么是",
    "啥是",
    "是什么",
    "有哪些表现",
    "有哪些症状",
    "有什么症状",
    "前兆",
    "早期信号",
    "科普",
    "区别",
    "怎么区分",
    "急救常识",
    "原理",
    "病因",
    "高危因素",
)

# 正在发生或急性发作的语境特征词（命中则禁止走科普豁免，与 Java 端同步）
_ACTIVE_ONSET_MARKERS: tuple[str, ...] = (
    "突然",
    "突发",
    "刚刚",
    "刚才",
    "现在",
    "此刻",
    "正在",
    "半小时",
    "小时",
    "分钟",
    "今天",
    "昨晚",
    "一直",
    "越来越",
    "伴随",
    "伴有",
    "测出",
    "测到",
    "烧到",
    "喘不过",
    "快不行",
    "救命",
    "怎么办",
)

# 超高热体温数值匹配正则（覆盖 40.0℃ ~ 42.9℃ 危险体温描述，前置非数字断言避免“140度”误触发）
_HIGH_FEVER_RE = re.compile(r"(?<!\d)(?:4[0-2](?:\.\d)?)\s*(?:度|℃|°c)", re.IGNORECASE)


def _has_active_keyword_match(clauses: list[str], keyword: str) -> bool:
    """
    在分句列表中检查关键词是否存在至少一次非否定语境的有效命中

    @param clauses 按标点切分后的分句列表
    @param keyword 待检测的高危关键词
    @return 存在未受同分句否定前缀修饰的命中时返回 True
    @author xiaoqi
    @date 2026-12-20
    """
    for clause in clauses:
        start = 0
        while True:
            idx = clause.find(keyword, start)
            if idx < 0:
                break
            prefix = clause[:idx]
            if not _NEGATION_PREFIX_RE.search(prefix):
                return True
            start = idx + len(keyword)
    return False


def _has_active_pattern_match(clauses: list[str], pattern: re.Pattern[str]) -> str | None:
    """
    在分句列表中检查正则模式是否存在至少一次非否定语境的有效命中

    @param clauses 按标点切分后的分句列表
    @param pattern 待匹配的正则对象
    @return 首个有效命中的原文片段，未命中返回 None
    @author xiaoqi
    @date 2026-12-20
    """
    for clause in clauses:
        for match in pattern.finditer(clause):
            prefix = clause[: match.start()]
            if not _NEGATION_PREFIX_RE.search(prefix):
                return match.group(0)
    return None


def _is_pure_science_inquiry(question: str, combined: str) -> bool:
    """
    判断当前问句是否属于不含急性发作信号的纯健康科普/预防提问

    @param question 当前轮用户提问文本
    @param combined 拼接最近两轮用户发言后的完整文本
    @return 命中科普意图且不存在急性发作信号时返回 True
    @author xiaoqi
    @date 2026-12-20
    """
    return (
        any(marker in question for marker in _SCIENCE_INTENT_MARKERS)
        and not any(marker in combined for marker in _ACTIVE_ONSET_MARKERS)
    )


async def guardrail_node(state: ConsultGraphState) -> dict[str, Any]:
    """
    检测急危重症信号并标记短路状态，同时支持同分句否定语境与纯科普意图豁免以降低误拦截

    @param state 当前问诊图状态字典
    @return 包含急危重症标记与触发原因的状态增量字典
    @author xiaoqi
    @date 2026-12-04
    """
    # 1、拼接当前提问与最近用户对话文本，并按分句切分限定否定作用域
    question = str(state.get("question") or "").strip()
    recent_user_text = " ".join(
        str(item.get("content") or "")
        for item in (state.get("history") or [])[-2:]
        if str(item.get("role") or "").strip().lower() == "user"
    )
    combined = f"{question} {recent_user_text}".strip()
    if not combined:
        return {
            "is_urgent": False,
            "urgent_reason": "",
        }
    clauses = [seg.strip() for seg in _CLAUSE_SPLIT_RE.split(combined) if seg.strip()]
    pure_science = _is_pure_science_inquiry(question, combined)

    # 2、逐词扫描全部出现位置，仅豁免同分句否定修饰或非自伤类纯科普提问
    for keyword in URGENT_KEYWORDS:
        if not _has_active_keyword_match(clauses, keyword):
            continue
        if pure_science and keyword not in NON_EXEMPT_URGENT_KEYWORDS:
            continue
        return {
            "is_urgent": True,
            "urgent_reason": f"检测到急危重症风险信号：{keyword}",
        }

    # 3、扫描超高热体温描述正则（超高热数值不做科普豁免，仅允许同分句否定豁免）
    fever_hit = _has_active_pattern_match(clauses, _HIGH_FEVER_RE)
    if fever_hit:
        return {
            "is_urgent": True,
            "urgent_reason": f"检测到超高热风险信号：{fever_hit}",
        }

    return {
        "is_urgent": False,
        "urgent_reason": "",
    }
