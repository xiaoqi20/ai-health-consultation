"""
Prompt 模板加载工具模块

@author xiaoqi
@date 2026-12-04
"""

from functools import lru_cache
from pathlib import Path

# Prompt 模板文件存放目录
_PROMPTS_DIR = Path(__file__).resolve().parent


@lru_cache
def load_prompt(filename: str) -> str:
    """
    按文件名读取并缓存 Prompt 模板文本

    @param filename 模板文件名称
    @return 去除首尾空白后的模板正文
    @author xiaoqi
    @date 2026-12-04
    """
    target = _PROMPTS_DIR / filename
    if not target.exists():
        raise FileNotFoundError(f"Prompt 模板文件不存在: {filename}")
    return target.read_text(encoding="utf-8").strip()
