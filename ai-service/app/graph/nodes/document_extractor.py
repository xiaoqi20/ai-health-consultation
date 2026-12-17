"""
LangGraph 病历资料与问诊附件实时提取节点（复用已解析文本、按预算实时抽取附件并按时间轴排序）

@author xiaoqi
@date 2026-12-15
"""

from collections.abc import Awaitable, Callable
from typing import Any

from app.core.config import Settings
from app.core.logging import get_logger
from app.graph.state import ConsultGraphState
from app.graph.streaming import emit_stage
from app.schemas.document import DocumentFileInput, DocumentParseRequest, LabItem
from app.services.medical_doc_parser import MedicalDocumentParser, redact_medical_pii

# 资料提取节点日志记录器（严格禁止记录提取正文或化验数值）
logger = get_logger(__name__)

# 默认单次问诊视觉解析总页数预算
DEFAULT_CONSULT_VLM_BUDGET = 4


def _normalize_date_sort_key(date_str: str) -> tuple[int, str]:
    """
    构造用于时间轴倒序排序的键，确保有规范日期的近期报告排在历史报告之前

    @param date_str 检查或就诊日期字符串
    @return (是否有有效日期标记, 日期字符串) 排序元组
    @author xiaoqi
    @date 2026-12-15
    """
    cleaned = (date_str or "").strip()
    if len(cleaned) >= 10 and cleaned[:4].isdigit():
        return (1, cleaned[:10])
    return (0, "")


def _extract_abnormal_names(lab_items: list[LabItem]) -> list[str]:
    """
    从结构化检验指标中提取异常指标名称列表（用于后续检索词增强）

    @param lab_items 结构化检验指标集合
    @return 去重后的异常指标名称列表
    @author xiaoqi
    @date 2026-12-15
    """
    names: list[str] = []
    for item in lab_items:
        if item.flag in {"HIGH", "LOW"} or item.needs_review:
            if item.name and item.name not in names and "[模糊待核对]" not in item.name:
                names.append(item.name)
    return names[:4]


def _to_file_inputs(raw_files: list[dict[str, Any]]) -> list[DocumentFileInput]:
    """
    筛选包含本地受控路径的附件元信息并转换为解析服务入参列表

    @param raw_files 原始附件字典列表
    @return 可解析的 DocumentFileInput 列表
    @author xiaoqi
    @date 2026-12-15
    """
    inputs: list[DocumentFileInput] = []
    for item in raw_files:
        file_path = str(item.get("filePath") or item.get("file_path") or "").strip()
        file_name = str(item.get("fileName") or item.get("file_name") or "未命名附件").strip()
        if not file_path:
            continue
        raw_id = item.get("fileId") if item.get("fileId") is not None else item.get("file_id")
        inputs.append(
            DocumentFileInput(
                file_id=int(raw_id) if raw_id is not None else None,
                file_name=file_name or "未命名附件",
                file_path=file_path,
                mime_type=item.get("mimeType") or item.get("mime_type"),
                file_ext=item.get("fileType") or item.get("file_type"),
            )
        )
    return inputs


def make_document_extractor_node(
    medical_doc_parser: MedicalDocumentParser | None = None,
    settings: Settings | None = None,
) -> Callable[[ConsultGraphState], Awaitable[dict[str, Any]]]:
    """
    构造绑定多模态文档解析服务的资料提取状态图节点

    @param medical_doc_parser 医疗文档多模态解析引擎
    @param settings 全局运行时配置
    @return 异步状态图提取节点函数
    @author xiaoqi
    @date 2026-12-15
    """

    async def _node(state: ConsultGraphState) -> dict[str, Any]:
        """
        执行关联健康资料与临时附件的文本复用、实时抽取及时间轴顺序编排

        @param state 当前问诊图状态字典
        @return 包含 parsed_doc_contexts、parsed_file_contexts 与 document_warnings 的状态增量
        @author xiaoqi
        @date 2026-12-15
        """
        user_id = int(state.get("user_id") or 1)
        remaining_vlm_budget = (
            settings.vlm_max_pages_per_consult if settings is not None else DEFAULT_CONSULT_VLM_BUDGET
        )
        warnings: list[str] = []
        parsed_docs: list[dict[str, Any]] = []
        parsed_files: list[dict[str, Any]] = []

        # 0、存在关联资料或本次上传附件时，上报真实的资料读取阶段
        if state.get("library_docs") or state.get("uploaded_files"):
            emit_stage(state, "reading_docs")

        # 1、优先处理健康资料库关联记录：已有预解析文本直接脱敏复用，否则按预算实时抽取附件
        for doc in state.get("library_docs") or []:
            doc_id = doc.get("docId") if doc.get("docId") is not None else doc.get("doc_id")
            title = str(doc.get("title") or "未命名资料").strip()
            doc_type_label = str(doc.get("docTypeLabel") or doc.get("doc_type_label") or "健康资料").strip()
            visit_date = str(doc.get("visitDate") or doc.get("visit_date") or "").strip()
            remark = str(doc.get("remark") or "").strip()
            pre_ocr = str(doc.get("ocrText") or doc.get("ocr_text") or "").strip()

            if pre_ocr:
                parsed_docs.append(
                    {
                        "docId": doc_id,
                        "title": title,
                        "docTypeLabel": doc_type_label,
                        "visitDate": visit_date,
                        "effectiveDate": visit_date,
                        "remark": remark,
                        "extractedText": redact_medical_pii(pre_ocr),
                        "abnormalNames": [],
                        "guardrailBlocked": False,
                        "guardrailReason": "",
                        "degraded": False,
                        "extractSource": "LIBRARY_CACHE",
                    }
                )
                continue

            doc_file_inputs = _to_file_inputs(list(doc.get("files") or []))
            if medical_doc_parser is not None and doc_file_inputs and remaining_vlm_budget > 0:
                try:
                    resp = await medical_doc_parser.parse_documents(
                        DocumentParseRequest(
                            user_id=user_id,
                            doc_id=int(doc_id) if doc_id is not None else None,
                            title=title,
                            doc_type_label=doc_type_label,
                            visit_date=visit_date or None,
                            files=doc_file_inputs,
                            max_vlm_pages=remaining_vlm_budget,
                        )
                    )
                    if resp.provider in {"openai", "hybrid"}:
                        remaining_vlm_budget = max(0, remaining_vlm_budget - max(1, resp.parsed_pages))
                    warnings.extend(resp.warnings)
                    effective_date = resp.exam_date or visit_date
                    parsed_docs.append(
                        {
                            "docId": doc_id,
                            "title": title,
                            "docTypeLabel": doc_type_label,
                            "visitDate": visit_date,
                            "effectiveDate": effective_date,
                            "remark": remark,
                            "extractedText": resp.formatted_text,
                            "abnormalNames": _extract_abnormal_names(resp.lab_items),
                            "guardrailBlocked": resp.guardrail_blocked,
                            "guardrailReason": resp.guardrail_reason,
                            "degraded": resp.degraded,
                            "extractSource": "REALTIME_PARSE",
                        }
                    )
                    continue
                except Exception as exc:
                    logger.warning("问诊实时提取资料库附件失败: docId=%s err=%s", doc_id, exc)
                    warnings.append(f"资料《{title}》实时提取失败，已保留元信息供参考")

            parsed_docs.append(
                {
                    "docId": doc_id,
                    "title": title,
                    "docTypeLabel": doc_type_label,
                    "visitDate": visit_date,
                    "effectiveDate": visit_date,
                    "remark": remark,
                    "extractedText": "",
                    "abnormalNames": [],
                    "guardrailBlocked": False,
                    "guardrailReason": "",
                    "degraded": True,
                    "extractSource": "METADATA_ONLY",
                }
            )

        # 2、按检查/就诊日期倒序排列健康资料，并标注时间轴顺序（防新旧报告混淆）
        parsed_docs.sort(
            key=lambda item: _normalize_date_sort_key(str(item.get("effectiveDate") or "")),
            reverse=True,
        )
        dated_count = sum(1 for item in parsed_docs if _normalize_date_sort_key(str(item.get("effectiveDate") or ""))[0] == 1)
        for idx, item in enumerate(parsed_docs):
            eff = str(item.get("effectiveDate") or "").strip()
            if dated_count > 1 and eff:
                item["timelineLabel"] = f"最新 · {eff}" if idx == 0 else f"历史 · {eff}"
            elif eff:
                item["timelineLabel"] = eff
            else:
                item["timelineLabel"] = "日期未标注"

        # 3、逐个处理本次随问上传的临时附件（严格受总页数预算与原始影像护栏约束）
        for raw_file in state.get("uploaded_files") or []:
            file_id = raw_file.get("fileId") if raw_file.get("fileId") is not None else raw_file.get("file_id")
            file_name = str(raw_file.get("fileName") or raw_file.get("file_name") or "未命名附件").strip()
            file_type = str(raw_file.get("fileType") or raw_file.get("file_type") or "").strip()
            file_inputs = _to_file_inputs([raw_file])

            if medical_doc_parser is not None and file_inputs and remaining_vlm_budget > 0:
                try:
                    resp = await medical_doc_parser.parse_documents(
                        DocumentParseRequest(
                            user_id=user_id,
                            title=file_name,
                            files=file_inputs,
                            max_vlm_pages=remaining_vlm_budget,
                        )
                    )
                    if resp.provider in {"openai", "hybrid"}:
                        remaining_vlm_budget = max(0, remaining_vlm_budget - max(1, resp.parsed_pages))
                    warnings.extend(resp.warnings)
                    parsed_files.append(
                        {
                            "fileId": file_id,
                            "fileName": file_name,
                            "fileType": file_type,
                            "extractedText": resp.formatted_text,
                            "abnormalNames": _extract_abnormal_names(resp.lab_items),
                            "guardrailBlocked": resp.guardrail_blocked,
                            "guardrailReason": resp.guardrail_reason,
                            "degraded": resp.degraded,
                            "parsedOk": not resp.guardrail_blocked and not resp.degraded,
                        }
                    )
                    continue
                except Exception as exc:
                    logger.warning("问诊实时提取临时附件失败: fileId=%s err=%s", file_id, exc)
                    warnings.append(f"附件《{file_name}》实时解析失败，已保留附件名供参考")

            parsed_files.append(
                {
                    "fileId": file_id,
                    "fileName": file_name,
                    "fileType": file_type,
                    "extractedText": "",
                    "abnormalNames": [],
                    "guardrailBlocked": False,
                    "guardrailReason": "",
                    "degraded": True,
                    "parsedOk": False,
                }
            )

        # 去重警告消息
        dedup_warnings: list[str] = []
        seen_warn: set[str] = set()
        for w in warnings:
            cleaned = str(w or "").strip()
            if cleaned and cleaned not in seen_warn:
                seen_warn.add(cleaned)
                dedup_warnings.append(cleaned)

        return {
            "parsed_doc_contexts": parsed_docs,
            "parsed_file_contexts": parsed_files,
            "document_warnings": dedup_warnings,
        }

    return _node


async def document_extractor_node(state: ConsultGraphState) -> dict[str, Any]:
    """
    默认无参文档提取节点，供静态图编译或无外部解析依赖的单元测试使用

    @param state 当前问诊图状态字典
    @return 包含标准化文档上下文的状态增量字典
    @author xiaoqi
    @date 2026-12-15
    """
    return await make_document_extractor_node()(state)
