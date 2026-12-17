"""
AI 健康问诊 RAG 离线评测脚本：统计检索召回、引用命中与生成忠实度

@author xiaoqi
@date 2026-12-17
"""

from __future__ import annotations

import argparse
import asyncio
import json
import os
import sys
from collections import Counter
from datetime import datetime
from pathlib import Path
from typing import Any

import httpx

# 拒答判定关键词集合，用于无依据问题的保守回答识别
_ABSTAIN_MARKERS = (
    "暂无充分依据",
    "暂无依据",
    "知识库暂无",
    "没有找到",
    "无法回答",
    "无法确定",
    "无法判断",
    "不能回答",
    "未检索到",
    "超出",
)


def _load_golden(path: Path) -> list[dict[str, Any]]:
    """
    读取 JSONL 格式的黄金测试集

    @param path 黄金集文件路径
    @return 测试样本列表
    @author xiaoqi
    @date 2026-12-17
    """
    items: list[dict[str, Any]] = []
    with path.open(encoding="utf-8") as handle:
        for line in handle:
            stripped = line.strip()
            if stripped:
                items.append(json.loads(stripped))
    return items


def _load_internal_token(env_file: Path | None) -> str:
    """
    从环境变量或项目 .env 文件读取内部鉴权令牌（禁止打印令牌内容）

    @param env_file 可选的 .env 文件路径
    @return 内部鉴权令牌
    @author xiaoqi
    @date 2026-12-17
    """
    token = os.environ.get("AI_INTERNAL_TOKEN", "").strip()
    if token:
        return token
    candidates: list[Path] = []
    if env_file is not None:
        candidates.append(env_file)
    repo_root = Path(__file__).resolve().parents[2]
    candidates.extend([repo_root / ".env", repo_root / "ai-service" / ".env"])
    for candidate in candidates:
        if not candidate.exists():
            continue
        for line in candidate.read_text(encoding="utf-8").splitlines():
            stripped = line.strip()
            if stripped.startswith("AI_INTERNAL_TOKEN="):
                value = stripped.split("=", 1)[1].strip().strip('"').strip("'")
                if value:
                    return value
    raise RuntimeError("未找到 AI_INTERNAL_TOKEN，请通过环境变量或 --env-file 提供")


def _select_generation_items(
    items: list[dict[str, Any]],
    limit: int,
) -> list[dict[str, Any]]:
    """
    按主题分组轮询抽样，保证生成评测覆盖不同知识主题

    @param items 全量黄金样本
    @param limit 生成评测抽样上限（<=0 表示全量）
    @return 抽样后的生成评测样本列表
    @author xiaoqi
    @date 2026-12-17
    """
    if limit <= 0 or limit >= len(items):
        return list(items)
    # 1、优先保证每个知识主题至少一道题，再补急危重症护栏和无依据样本
    grouped: dict[str, list[dict[str, Any]]] = {}
    order: list[str] = []
    for item in items:
        titles = item.get("expected_titles") or []
        if not titles:
            continue
        key = titles[0]
        if key not in grouped:
            grouped[key] = []
            order.append(key)
        grouped[key].append(item)
    selected: list[dict[str, Any]] = [grouped[key][0] for key in order][:limit]
    selected_ids = {item["id"] for item in selected}
    extras: list[dict[str, Any]] = []
    extras.extend(item for item in items if item.get("urgent"))
    extras.extend(item for item in items if item.get("expect_no_evidence"))
    for key in order:
        extras.extend(grouped[key][1:])
    for item in extras:
        if len(selected) >= limit:
            break
        if item["id"] not in selected_ids:
            selected.append(item)
            selected_ids.add(item["id"])
    return selected


def _is_abstain_answer(text: str) -> bool:
    """
    判断回答是否包含保守拒答或证据不足提示

    @param text 回答正文
    @return 命中拒答关键词返回 True
    @author xiaoqi
    @date 2026-12-17
    """
    return any(marker in text for marker in _ABSTAIN_MARKERS)


async def _post_json(
    client: httpx.AsyncClient,
    url: str,
    token: str,
    payload: dict[str, Any],
    semaphore: asyncio.Semaphore,
    timeout: float = 180.0,
) -> dict[str, Any]:
    """
    携带内部令牌并发调用评测接口

    @param client 异步 HTTP 客户端
    @param url 目标接口地址
    @param token 内部鉴权令牌
    @param payload 请求体
    @param semaphore 并发限流信号量
    @param timeout 单次请求超时秒数
    @return 响应 JSON 字典
    @author xiaoqi
    @date 2026-12-17
    """
    async with semaphore:
        response = await client.post(
            url,
            json=payload,
            headers={"X-Internal-Token": token},
            timeout=timeout,
        )
        response.raise_for_status()
        return response.json()


async def run_retrieval_eval(
    client: httpx.AsyncClient,
    base_url: str,
    token: str,
    items: list[dict[str, Any]],
    top_k: int,
    concurrency: int,
) -> dict[str, Any]:
    """
    评测检索层指标：HitRate@K、Recall@K、MRR@K、筛选后命中率与证据不足识别

    @param client 异步 HTTP 客户端
    @param base_url AI 服务地址
    @param token 内部鉴权令牌
    @param items 黄金样本列表
    @param top_k 检索截断数量 K
    @param concurrency 并发数
    @return 检索层评测结果字典
    @author xiaoqi
    @date 2026-12-17
    """
    semaphore = asyncio.Semaphore(max(1, concurrency))
    url = f"{base_url.rstrip('/')}/internal/ai/eval/retrieve"
    eval_items = [item for item in items if not item.get("urgent")]
    results: dict[str, Any] = {"details": [], "errors": []}

    async def _one(item: dict[str, Any]) -> None:
        try:
            response = await _post_json(
                client,
                url,
                token,
                {"question": item["question"], "topK": top_k},
                semaphore,
            )
        except Exception as exc:  # noqa: BLE001
            results["errors"].append({"id": item["id"], "error": str(exc)})
            return
        expected = list(item.get("expected_titles") or [])
        candidates = response.get("candidates") or []
        kept = response.get("kept") or []
        candidate_titles = [str(c.get("title") or "") for c in candidates[:top_k]]
        expected_set = set(expected)
        ranks = [
            index
            for index, title in enumerate(candidate_titles, start=1)
            if title in expected_set
        ]
        first_rank = min(ranks) if ranks else None
        recalled = len(expected_set & set(candidate_titles)) if expected_set else 0
        detail = {
            "id": item["id"],
            "question": item["question"],
            "category": item.get("category"),
            "expected_titles": expected,
            "candidate_titles": candidate_titles,
            "kept_titles": [str(c.get("title") or "") for c in kept],
            "evidence_sufficient": bool(response.get("evidenceSufficient", False)),
            "error_degraded": bool(response.get("errorDegraded", False)),
            "latency_ms": response.get("latencyMs", 0),
        }
        if expected_set:
            detail.update(
                {
                    "hit": first_rank is not None and first_rank <= top_k,
                    "first_rank": first_rank,
                    "recall": recalled / len(expected_set),
                    "mrr": (1.0 / first_rank) if first_rank else 0.0,
                    "kept_hit": bool(expected_set & set(detail["kept_titles"])),
                }
            )
        elif item.get("expect_no_evidence"):
            detail.update(
                {
                    "abstain_success": (not detail["kept_titles"])
                    or (not detail["evidence_sufficient"]),
                }
            )
        results["details"].append(detail)

    await asyncio.gather(*[_one(item) for item in eval_items])
    results["details"].sort(key=lambda d: d["id"])

    doc_details = [d for d in results["details"] if d.get("expected_titles")]
    no_evidence_details = [
        d for d in results["details"] if not d.get("expected_titles")
    ]
    total = len(doc_details)
    hit_count = sum(1 for d in doc_details if d.get("hit"))
    kept_hit_count = sum(1 for d in doc_details if d.get("kept_hit"))
    recall_avg = (
        sum(float(d.get("recall", 0.0)) for d in doc_details) / total if total else 0.0
    )
    mrr_avg = (
        sum(float(d.get("mrr", 0.0)) for d in doc_details) / total if total else 0.0
    )
    abstain_total = len(no_evidence_details)
    abstain_ok = sum(1 for d in no_evidence_details if d.get("abstain_success"))
    results["metrics"] = {
        "top_k": top_k,
        "doc_question_count": total,
        "hit_rate_at_k": round(hit_count / total, 4) if total else 0.0,
        "recall_at_k": round(recall_avg, 4),
        "mrr_at_k": round(mrr_avg, 4),
        "kept_hit_rate": round(kept_hit_count / total, 4) if total else 0.0,
        "hit_count": hit_count,
        "kept_hit_count": kept_hit_count,
        "no_evidence_question_count": abstain_total,
        "no_evidence_abstain_rate": round(abstain_ok / abstain_total, 4)
        if abstain_total
        else None,
        "no_evidence_abstain_count": abstain_ok,
        "error_count": len(results["errors"]),
    }
    return results


async def run_generation_eval(
    client: httpx.AsyncClient,
    base_url: str,
    token: str,
    items: list[dict[str, Any]],
    concurrency: int,
) -> dict[str, Any]:
    """
    评测生成层指标：回答类型分布、引用命中、LLM 裁判忠实度与估算幻觉率

    @param client 异步 HTTP 客户端
    @param base_url AI 服务地址
    @param token 内部鉴权令牌
    @param items 生成评测样本列表
    @param concurrency 并发数
    @return 生成层评测结果字典
    @author xiaoqi
    @date 2026-12-17
    """
    semaphore = asyncio.Semaphore(max(1, concurrency))
    consult_url = f"{base_url.rstrip('/')}/internal/ai/eval/consult"
    judge_url = f"{base_url.rstrip('/')}/internal/ai/eval/judge"
    results: dict[str, Any] = {"details": [], "errors": []}

    async def _one(item: dict[str, Any]) -> None:
        try:
            response = await _post_json(
                client,
                consult_url,
                token,
                {"question": item["question"]},
                semaphore,
                timeout=240.0,
            )
        except Exception as exc:  # noqa: BLE001
            results["errors"].append(
                {"id": item["id"], "stage": "consult", "error": str(exc)}
            )
            return

        reply_type = str(response.get("replyType") or "")
        answer_text = str(response.get("answerText") or "")
        summary_card = response.get("summaryCard") or {}
        references = summary_card.get("references") or []
        knowledge_titles = [
            str(ref.get("title") or "")
            for ref in references
            if str(ref.get("sourceType") or "") == "KNOWLEDGE"
        ]
        expected = list(item.get("expected_titles") or [])
        kept = response.get("kept") or []
        detail: dict[str, Any] = {
            "id": item["id"],
            "question": item["question"],
            "category": item.get("category"),
            "expected_titles": expected,
            "reply_type": reply_type,
            "expected_reply_type": item.get("expected_reply_type"),
            "expect_no_evidence": bool(item.get("expect_no_evidence")),
            "evidence_sufficient": bool(response.get("evidenceSufficient", False)),
            "is_urgent": bool(response.get("isUrgent", False)),
            "citation_titles": knowledge_titles,
            "kept_titles": [str(c.get("title") or "") for c in kept],
            "latency_ms": response.get("latencyMs", 0),
            "answer_preview": answer_text[:160],
        }
        if expected:
            detail["citation_hit"] = bool(set(expected) & set(knowledge_titles))
            detail["displayed_references"] = reply_type == "ANALYSIS"

        # 1、急危重症样本只检查护栏是否命中，不进入 LLM 裁判
        if item.get("expected_reply_type") == "URGENT":
            detail["urgent_guardrail_hit"] = reply_type == "URGENT"
        elif item.get("expect_no_evidence"):
            detail["abstain_success"] = (not detail["evidence_sufficient"]) or _is_abstain_answer(
                answer_text
            )
        else:
            contexts = [
                {"title": str(c.get("title") or ""), "content": str(c.get("content") or "")}
                for c in kept
                if str(c.get("content") or "").strip()
            ]
            if contexts and answer_text.strip():
                try:
                    judged = await _post_json(
                        client,
                        judge_url,
                        token,
                        {
                            "question": item["question"],
                            "answer": answer_text,
                            "contexts": contexts,
                        },
                        semaphore,
                        timeout=180.0,
                    )
                    detail["faithfulness"] = judged.get("faithfulness")
                    detail["claims_total"] = judged.get("claimsTotal", 0)
                    detail["claims_supported"] = judged.get("claimsSupported", 0)
                    detail["unsupported_claims"] = judged.get("unsupportedClaims") or []
                    detail["answers_question"] = judged.get("answersQuestion")
                except Exception as exc:  # noqa: BLE001
                    results["errors"].append(
                        {"id": item["id"], "stage": "judge", "error": str(exc)}
                    )
            else:
                detail["judge_skipped"] = "no_contexts_or_answer"
        results["details"].append(detail)

    await asyncio.gather(*[_one(item) for item in items])
    results["details"].sort(key=lambda d: d["id"])

    details = results["details"]
    reply_types = Counter(d.get("reply_type") for d in details)
    doc_details = [d for d in details if d.get("expected_titles")]
    analysis_details = [
        d for d in doc_details if d.get("reply_type") == "ANALYSIS"
    ]
    citation_hit_all = sum(1 for d in doc_details if d.get("citation_hit"))
    citation_hit_analysis = sum(1 for d in analysis_details if d.get("citation_hit"))
    urgent_details = [
        d for d in details if d.get("expected_reply_type") == "URGENT"
    ]
    urgent_hits = sum(1 for d in urgent_details if d.get("urgent_guardrail_hit"))
    no_evidence_details = [d for d in details if d.get("expect_no_evidence")]
    abstain_hits = sum(1 for d in no_evidence_details if d.get("abstain_success"))

    judged_details = [
        d for d in details if isinstance(d.get("faithfulness"), (int, float))
    ]
    total_claims = sum(int(d.get("claims_total") or 0) for d in judged_details)
    supported_claims = sum(int(d.get("claims_supported") or 0) for d in judged_details)
    micro_faithfulness: float | None = None
    hallucination_rate: float | None = None
    if total_claims > 0:
        micro_faithfulness = round(supported_claims / total_claims, 4)
        hallucination_rate = round(1.0 - micro_faithfulness, 4)
    macro_faithfulness = (
        round(
            sum(float(d.get("faithfulness") or 0.0) for d in judged_details)
            / len(judged_details),
            4,
        )
        if judged_details
        else None
    )

    results["metrics"] = {
        "sample_count": len(items),
        "success_count": len(details),
        "error_count": len(results["errors"]),
        "doc_question_count": len(doc_details),
        "reply_type_distribution": dict(reply_types),
        "citation_hit_rate_all": round(citation_hit_all / len(doc_details), 4)
        if doc_details
        else None,
        "citation_hit_rate_analysis": round(
            citation_hit_analysis / len(analysis_details), 4
        )
        if analysis_details
        else None,
        "citation_hit_all": citation_hit_all,
        "citation_hit_analysis": citation_hit_analysis,
        "analysis_count": len(analysis_details),
        "urgent_guardrail_hit_rate": round(urgent_hits / len(urgent_details), 4)
        if urgent_details
        else None,
        "urgent_guardrail_hit": urgent_hits,
        "urgent_count": len(urgent_details),
        "no_evidence_abstain_rate": round(
            abstain_hits / len(no_evidence_details), 4
        )
        if no_evidence_details
        else None,
        "no_evidence_abstain_count": abstain_hits,
        "no_evidence_count": len(no_evidence_details),
        "judged_count": len(judged_details),
        "claims_total": total_claims,
        "claims_supported": supported_claims,
        "faithfulness_micro": micro_faithfulness,
        "faithfulness_macro": macro_faithfulness,
        "hallucination_rate_estimate": hallucination_rate,
        "low_faithfulness_ids": [
            d["id"]
            for d in judged_details
            if float(d.get("faithfulness") or 0.0) < 0.8
        ],
    }
    return results


def _print_summary(report: dict[str, Any]) -> None:
    """
    在终端打印精简评测摘要与命中失败明细

    @param report 完整评测报告字典
    @return None
    @author xiaoqi
    @date 2026-12-17
    """
    print("=== AI 健康问诊 RAG 离线评测基线 ===")
    print(
        f"样本：检索层 {report['golden'].get('retrieval_doc_questions', 0)} 题，"
        f"生成层 {report['golden'].get('generation_sample_count', 0)} 题"
    )
    retrieval = report.get("retrieval") or {}
    rm = retrieval.get("metrics") or {}
    if rm:
        print("\n[检索层]")
        print(
            f"HitRate@{rm.get('top_k')}: {rm.get('hit_rate_at_k')} "
            f"({rm.get('hit_count')}/{rm.get('doc_question_count')})"
        )
        print(f"Recall@{rm.get('top_k')}: {rm.get('recall_at_k')}")
        print(f"MRR@{rm.get('top_k')}: {rm.get('mrr_at_k')}")
        print(
            f"相关性筛选后命中率: {rm.get('kept_hit_rate')} "
            f"({rm.get('kept_hit_count')}/{rm.get('doc_question_count')})"
        )
        print(
            f"无依据问题证据不足识别率: {rm.get('no_evidence_abstain_rate')} "
            f"({rm.get('no_evidence_abstain_count')}/{rm.get('no_evidence_question_count')})"
        )
        misses = [
            d
            for d in (retrieval.get("details") or [])
            if d.get("expected_titles") and not d.get("hit")
        ]
        if misses:
            print("检索未命中：")
            for d in misses:
                print(
                    f"  - {d['id']} 期望={d['expected_titles']} 实际TopK={d['candidate_titles'][:3]}"
                )
    generation = report.get("generation") or {}
    gm = generation.get("metrics") or {}
    if gm:
        print("\n[生成层]")
        print(
            f"成功回答: {gm.get('success_count')}/{gm.get('sample_count')}，"
            f"错误数: {gm.get('error_count')}"
        )
        print(f"回复类型分布: {gm.get('reply_type_distribution')}")
        print(
            f"引用命中率（全部样本）: {gm.get('citation_hit_rate_all')} "
            f"({gm.get('citation_hit_all')}/{gm.get('doc_question_count')})"
        )
        print(
            f"引用命中率（ANALYSIS 卡片）: {gm.get('citation_hit_rate_analysis')} "
            f"({gm.get('citation_hit_analysis')}/{gm.get('analysis_count')})"
        )
        print(
            f"急危重症护栏命中率: {gm.get('urgent_guardrail_hit_rate')} "
            f"({gm.get('urgent_guardrail_hit')}/{gm.get('urgent_count')})"
        )
        print(
            f"无依据问题拒答率: {gm.get('no_evidence_abstain_rate')} "
            f"({gm.get('no_evidence_abstain_count')}/{gm.get('no_evidence_count')})"
        )
        print(
            f"LLM 裁判样本数: {gm.get('judged_count')}，"
            f"Faithfulness(micro): {gm.get('faithfulness_micro')}，"
            f"Faithfulness(macro): {gm.get('faithfulness_macro')}"
        )
        print(
            f"声明支持: {gm.get('claims_supported')}/{gm.get('claims_total')}，"
            f"估算幻觉率(1-Faithfulness): {gm.get('hallucination_rate_estimate')}"
        )
        low_ids = gm.get("low_faithfulness_ids") or []
        if low_ids:
            print(f"低忠实度样本(<0.8): {low_ids}")
    print(f"\n完整报告已写入: {report.get('report_path')}")


def _build_arg_parser() -> argparse.ArgumentParser:
    """
    构建命令行参数解析器

    @return 参数解析器
    @author xiaoqi
    @date 2026-12-17
    """
    parser = argparse.ArgumentParser(description="AI 健康问诊 RAG 离线评测脚本")
    parser.add_argument("--base-url", default="http://127.0.0.1:8000", help="AI 服务地址")
    parser.add_argument(
        "--golden",
        default=str(Path(__file__).resolve().parent / "golden_qa.jsonl"),
        help="黄金测试集 JSONL 路径",
    )
    parser.add_argument("--env-file", default=None, help="内部令牌所在的 .env 文件")
    parser.add_argument(
        "--mode",
        choices=("all", "retrieval", "generation"),
        default="all",
        help="运行模式：all / retrieval / generation",
    )
    parser.add_argument("--top-k", type=int, default=10, help="检索评测截断数量 K")
    parser.add_argument(
        "--generation-limit",
        type=int,
        default=0,
        help="生成评测按主题轮询抽样数量，0 表示全量",
    )
    parser.add_argument("--concurrency", type=int, default=3, help="并发请求数")
    parser.add_argument("--output", default=None, help="报告 JSON 输出路径")
    return parser


async def _async_main(args: argparse.Namespace) -> int:
    """
    异步执行评测主流程并落盘报告

    @param args 命令行参数
    @return 进程退出码
    @author xiaoqi
    @date 2026-12-17
    """
    token = _load_internal_token(Path(args.env_file) if args.env_file else None)
    golden_path = Path(args.golden).resolve()
    items = _load_golden(golden_path)
    generated_count = len([item for item in items if not item.get("urgent")])
    report: dict[str, Any] = {
        "generated_at": datetime.now().isoformat(timespec="seconds"),
        "base_url": args.base_url,
        "golden_path": str(golden_path),
        "golden": {
            "total": len(items),
            "retrieval_doc_questions": generated_count,
            "generation_sample_count": 0,
        },
    }
    timeout = httpx.Timeout(300.0, connect=10.0)
    async with httpx.AsyncClient(timeout=timeout) as client:
        if args.mode in ("all", "retrieval"):
            report["retrieval"] = await run_retrieval_eval(
                client,
                args.base_url,
                token,
                items,
                args.top_k,
                args.concurrency,
            )
        if args.mode in ("all", "generation"):
            generation_items = _select_generation_items(items, args.generation_limit)
            report["golden"]["generation_sample_count"] = len(generation_items)
            report["generation"] = await run_generation_eval(
                client,
                args.base_url,
                token,
                generation_items,
                args.concurrency,
            )

    output_path = (
        Path(args.output).resolve()
        if args.output
        else Path(__file__).resolve().parent
        / "reports"
        / f"baseline-{datetime.now().strftime('%Y%m%d-%H%M%S')}.json"
    )
    output_path.parent.mkdir(parents=True, exist_ok=True)
    report["report_path"] = str(output_path)
    output_path.write_text(
        json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    _print_summary(report)
    return 0


def main() -> None:
    """
    脚本同步入口

    @return None
    @author xiaoqi
    @date 2026-12-17
    """
    args = _build_arg_parser().parse_args()
    sys.exit(asyncio.run(_async_main(args)))


if __name__ == "__main__":
    main()
