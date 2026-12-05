package com.aihealth.module.knowledge.service;

import com.aihealth.common.result.PageVO;
import com.aihealth.module.knowledge.dto.CreateKnowledgeDocDTO;
import com.aihealth.module.knowledge.dto.UpdateKnowledgeDocDTO;
import com.aihealth.module.knowledge.vo.RagKnowledgeDocVO;
import org.springframework.web.multipart.MultipartFile;

/**
 * 管理端 RAG 医学知识库管理服务接口
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
public interface KnowledgeDocService {

    /**
     * 按关键词、医学分类、索引状态与审校状态分页检索知识库文档
     *
     * @param keyword      可选关键词（匹配标题、原始文件名或权威出处）
     * @param category     可选医学分类标签
     * @param indexStatus  可选向量索引状态
     * @param reviewStatus 可选内容审校状态
     * @param pageNum      当前页码（从 1 开始）
     * @param pageSize     每页条数
     * @return 知识库文档分页结果
     * @author xiaoqi
     * @date 2026-12-05
     */
    PageVO<RagKnowledgeDocVO> pageDocs(
            String keyword,
            String category,
            String indexStatus,
            String reviewStatus,
            int pageNum,
            int pageSize
    );

    /**
     * 查询单份知识库文档详情
     *
     * @param id 知识库文档主键 ID
     * @return 知识库文档详情视图
     * @author xiaoqi
     * @date 2026-12-05
     */
    RagKnowledgeDocVO getDocDetail(Long id);

    /**
     * 上传医学知识文档落盘并登记元数据，按需同步触发向量化入库
     *
     * @param adminId 当前操作管理员 ID
     * @param file    上传文档文件（PDF / TXT / MD）
     * @param dto     表单元信息与自动入库标记
     * @return 新建后的知识库文档视图（含最新索引状态）
     * @author xiaoqi
     * @date 2026-12-05
     */
    RagKnowledgeDocVO createDoc(Long adminId, MultipartFile file, CreateKnowledgeDocDTO dto);

    /**
     * 更新知识库文档元信息与审校状态，归档时同步清理已有向量索引
     *
     * @param adminId 当前操作管理员 ID
     * @param id      知识库文档主键 ID
     * @param dto     更新参数对象
     * @return 更新后的知识库文档视图
     * @author xiaoqi
     * @date 2026-12-05
     */
    RagKnowledgeDocVO updateDoc(Long adminId, Long id, UpdateKnowledgeDocDTO dto);

    /**
     * 触发或重建指定知识库文档的向量索引
     *
     * @param id 知识库文档主键 ID
     * @return 同步完成后的知识库文档视图
     * @author xiaoqi
     * @date 2026-12-05
     */
    RagKnowledgeDocVO reindexDoc(Long id);

    /**
     * 逻辑删除知识库文档并通知 AI 服务清理对应向量索引
     *
     * @param id 知识库文档主键 ID
     * @author xiaoqi
     * @date 2026-12-05
     */
    void deleteDoc(Long id);
}
