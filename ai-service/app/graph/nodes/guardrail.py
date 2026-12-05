"""
急危重症关键词与高风险意图安全护栏节点

@author xiaoqi
@date 2026-12-04
"""

import re
from typing import Any

from app.graph.state import ConsultGraphState

# 急危重症及高风险自伤意图关键词清单（触发后立即短路引导线下急诊）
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

# 超高热体温数值匹配正则（覆盖 40.0℃ ~ 42.9℃ 危险体温描述）
_HIGH_FEVER_RE = re.compile(r"(?:4[0-2](?:\.\d)?)\s*(?:度|℃|°c)", re.IGNORECASE)


async def guardrail_node(state: ConsultGraphState) -> dict[str, Any]:
    """
    检测急危重症信号并标记短路状态，确保高危症状第一时间引导线下急诊就医

    @param state 当前问诊图状态字典
    @return 包含急危重症标记与触发原因的状态增量字典
    @author xiaoqi
    @date 2026-12-04
    """
    # 1、拼接当前提问与最近用户对话文本用于高危信号扫描
    question = str(state.get("question") or "").strip()
    recent_user_text = " ".join(
        str(item.get("content") or "")
        for item in (state.get("history") or [])[-2:]
        if item.get("role") == "user"
    )
    combined = f"{question} {recent_user_text}".strip()

    # 2、匹配急危重症关键词清单，命中则立即短路
    for keyword in URGENT_KEYWORDS:
        if keyword in combined:
            return {
                "is_urgent": True,
                "urgent_reason": f"检测到急危重症风险信号：{keyword}",
            }

    # 3、匹配超高热体温描述正则
    fever_match = _HIGH_FEVER_RE.search(combined)
    if fever_match:
        return {
            "is_urgent": True,
            "urgent_reason": f"检测到超高热风险信号：{fever_match.group(0)}",
        }

    return {
        "is_urgent": False,
        "urgent_reason": "",
    }
