"""
初始医学科普种子文档预加载与命令行导入工具

@author xiaoqi
@date 2026-12-04
"""

import asyncio
from dataclasses import dataclass
from pathlib import Path

from app.core.config import get_settings
from app.core.logging import get_logger, setup_logging
from app.schemas.rag import RagDocIndexRequest
from app.services.document_parser import DocumentParser
from app.services.embeddings import EmbeddingService
from app.services.milvus_store import MilvusStore

# 种子加载模块日志记录器
logger = get_logger(__name__)

# 内置医学科普种子文档所在目录路径
_SEED_DIR = Path(__file__).resolve().parent.parent / "data" / "seed_docs"


@dataclass(frozen=True, slots=True)
class SeedDocSpec:
    """
    内置科普种子文档元数据描述

    @param doc_id 种子文档唯一标识
    @param title 文档标题
    @param category 医学分类标签
    @param source 权威科普出处说明
    @param version 文档版本号
    @param filename 本地 Markdown 文件名
    @author xiaoqi
    @date 2026-12-04
    """

    doc_id: int
    title: str
    category: str
    source: str
    version: str
    filename: str


# 内置 5 篇初始医学科普种子文档清单
SEED_DOC_SPECS: tuple[SeedDocSpec, ...] = (
    SeedDocSpec(
        doc_id=1001,
        title="成人高血压居家监测与生活方式参考指南",
        category="慢病",
        source="国家基层高血压防治科普参考",
        version="v1.0",
        filename="1001_hypertension_home_monitoring.md",
    ),
    SeedDocSpec(
        doc_id=1002,
        title="上呼吸道感染与发热居家护理及就医参考",
        category="内科",
        source="居民常见急性呼吸道症状居家指引",
        version="v1.0",
        filename="1002_upper_respiratory_care.md",
    ),
    SeedDocSpec(
        doc_id=1003,
        title="血糖日常监测与控糖生活方式参考",
        category="慢病",
        source="居民血糖自我管理健康科普",
        version="v1.0",
        filename="1003_blood_glucose_management.md",
    ),
    SeedDocSpec(
        doc_id=1004,
        title="用药安全核对与防重复用药参考须知",
        category="用药",
        source="安全合理用药科普手册",
        version="v1.0",
        filename="1004_medication_safety_basics.md",
    ),
    SeedDocSpec(
        doc_id=1005,
        title="体检报告与常见化验单阅读及复查准备指南",
        category="科普",
        source="健康体检报告解读与复诊指南",
        version="v1.0",
        filename="1005_medical_report_reading_guide.md",
    ),
)


async def load_seed_documents(
    parser: DocumentParser,
    embeddings: EmbeddingService,
    milvus_store: MilvusStore,
) -> int:
    """
    解析并将内置医学科普种子文档导入当前向量存储

    @param parser 医学文档解析切片服务
    @param embeddings 文本向量化服务
    @param milvus_store 向量存储与混合检索服务
    @return 成功写入的医学知识切片总数
    @author xiaoqi
    @date 2026-12-04
    """
    total_chunks = 0
    for spec in SEED_DOC_SPECS:
        # 1、定位种子文件并跳过缺失项
        file_path = _SEED_DIR / spec.filename
        if not file_path.exists():
            logger.warning("种子文档缺失，已跳过: %s", spec.filename)
            continue

        # 2、构造标准入库请求并在线程池执行文档切片（内置种子直接以正文传入，不走外部路径白名单）
        seed_text = await asyncio.to_thread(file_path.read_text, encoding="utf-8")
        req = RagDocIndexRequest(
            doc_id=spec.doc_id,
            title=spec.title,
            category=spec.category,
            source=spec.source,
            version=spec.version,
            file_ext="md",
            raw_text=seed_text,
            updated_at="2026-12-04 00:00:00",
        )
        chunks = await asyncio.to_thread(parser.parse_and_split, req)

        # 3、生成稠密向量并按文档标识幂等重建索引
        vectors = await embeddings.embed_documents([chunk.content for chunk in chunks])
        await milvus_store.delete_by_doc_id(spec.doc_id)
        written = await milvus_store.upsert_chunks(chunks, vectors)
        total_chunks += written

    logger.info(
        "内置医学科普种子文档预加载完成: docs=%d chunks=%d mode=%s",
        len(SEED_DOC_SPECS),
        total_chunks,
        milvus_store.backend_mode,
    )
    return total_chunks


async def _run_cli() -> None:
    """
    命令行独立运行种子导入（用于启动 Milvus Standalone 后一键灌入初始知识库）

    @return None
    @author xiaoqi
    @date 2026-12-04
    """
    settings = get_settings()
    setup_logging(settings.log_level)

    parser = DocumentParser(
        chunk_size=settings.rag_chunk_size,
        chunk_overlap=settings.rag_chunk_overlap,
    )
    embeddings = EmbeddingService(settings)
    milvus_store = MilvusStore(settings)

    await milvus_store.initialize()
    await embeddings.initialize()
    try:
        total = await load_seed_documents(parser, embeddings, milvus_store)
        print(f"Seed load complete: chunks={total}, mode={milvus_store.backend_mode}")
    finally:
        await embeddings.close()
        await milvus_store.close()


if __name__ == "__main__":
    asyncio.run(_run_cli())
