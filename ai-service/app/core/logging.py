"""
脱敏结构化日志配置底座

@author xiaoqi
@date 2026-12-04
"""

import logging
import re

# 中国大陆 11 位手机号匹配正则，用于日志脱敏遮盖中间四位
_PHONE_PATTERN = re.compile(r"(?<!\d)(1[3-9]\d)\d{4}(\d{4})(?!\d)")


def setup_logging(level: str = "INFO") -> None:
    """
    初始化应用基础日志格式与第三方组件日志级别

    @param level 目标日志输出级别名称（如 INFO / DEBUG / WARNING）
    @return None
    @author xiaoqi
    @date 2026-12-04
    """
    numeric_level = getattr(logging, level.upper(), logging.INFO)
    logging.basicConfig(
        level=numeric_level,
        format="%(asctime)s | %(levelname)s | %(name)s | %(message)s",
    )
    logging.getLogger("httpx").setLevel(logging.WARNING)
    logging.getLogger("pymilvus").setLevel(logging.WARNING)


def get_logger(name: str) -> logging.Logger:
    """
    按模块名获取标准日志记录器

    @param name 模块名称
    @return Python 标准 Logger 实例
    @author xiaoqi
    @date 2026-12-04
    """
    return logging.getLogger(name)


def mask_sensitive_text(text: str | None, max_len: int = 80) -> str:
    """
    日志安全脱敏辅助函数，避免完整病历正文或手机号直接写入日志

    @param text 原始敏感文本
    @param max_len 日志允许保留的最大字符长度
    @return 脱敏并截断后的安全文本
    @author xiaoqi
    @date 2026-12-04
    """
    if not text:
        return ""
    masked = _PHONE_PATTERN.sub(r"\1****\2", text.strip())
    if len(masked) > max_len:
        return f"{masked[:max_len]}...(已截断)"
    return masked
