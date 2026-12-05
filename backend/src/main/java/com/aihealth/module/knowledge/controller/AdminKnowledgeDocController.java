package com.aihealth.module.knowledge.controller;

import com.aihealth.common.result.PageVO;
import com.aihealth.common.result.Result;
import com.aihealth.module.knowledge.dto.CreateKnowledgeDocDTO;
import com.aihealth.module.knowledge.dto.UpdateKnowledgeDocDTO;
import com.aihealth.module.knowledge.service.KnowledgeDocService;
import com.aihealth.module.knowledge.vo.RagKnowledgeDocVO;
import com.aihealth.security.SecurityUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 管理端 RAG 医学知识库管理接口控制器（/api/admin/knowledge-docs/**）
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@Tag(name = "Admin-RAG 医学知识库")
@RestController
@RequestMapping("/api/admin/knowledge-docs")
public class AdminKnowledgeDocController {

    private final KnowledgeDocService knowledgeDocService;

    public AdminKnowledgeDocController(KnowledgeDocService knowledgeDocService) {
        this.knowledgeDocService = knowledgeDocService;
    }

    /**
     * 分页检索医学知识库文档列表
     *
     * @param keyword      可选检索关键词
     * @param category     可选医学分类标签
     * @param indexStatus  可选向量索引状态
     * @param reviewStatus 可选内容审校状态
     * @param pageNum      当前页码（默认 1）
     * @param pageSize     每页条数（默认 10）
     * @return 知识库文档分页结果
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Operation(summary = "分页检索知识库文档", description = "需 ROLE_ADMIN 鉴权；支持关键词、医学分类、向量索引状态与审校状态筛选")
    @GetMapping
    public Result<PageVO<RagKnowledgeDocVO>> pageDocs(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "category", required = false) String category,
            @RequestParam(value = "indexStatus", required = false) String indexStatus,
            @RequestParam(value = "reviewStatus", required = false) String reviewStatus,
            @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize
    ) {
        return Result.ok(knowledgeDocService.pageDocs(
                keyword,
                category,
                indexStatus,
                reviewStatus,
                pageNum,
                pageSize
        ));
    }

    /**
     * 查看单份知识库文档详情
     *
     * @param id 知识库文档主键 ID
     * @return 知识库文档详情视图
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Operation(summary = "查看知识库文档详情", description = "需 ROLE_ADMIN 鉴权；返回文档元信息、切片统计与入库失败详情")
    @GetMapping("/{id}")
    public Result<RagKnowledgeDocVO> getDocDetail(
            @PathVariable @Positive(message = "知识库文档 ID 必须为正整数") Long id
    ) {
        return Result.ok(knowledgeDocService.getDocDetail(id));
    }

    /**
     * 上传医学知识文档并登记元数据，按需自动触发向量化入库
     *
     * @param file multipart 文档文件（仅支持 PDF / TXT / MD，<= 10MB）
     * @param dto  文档元信息与自动入库标记
     * @return 新建后的知识库文档视图
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Operation(summary = "上传并创建知识库文档", description = "需 ROLE_ADMIN 鉴权；校验 PDF/TXT/MD 与 <= 10MB 限制后落盘并登记")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<RagKnowledgeDocVO> createDoc(
            @RequestParam("file") MultipartFile file,
            @Valid @ModelAttribute CreateKnowledgeDocDTO dto
    ) {
        Long adminId = SecurityUserContext.getCurrentUserId();
        return Result.ok(knowledgeDocService.createDoc(adminId, file, dto));
    }

    /**
     * 编辑知识库文档元信息与审校状态
     *
     * @param id  知识库文档主键 ID
     * @param dto 编辑参数请求体
     * @return 更新后的知识库文档视图
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Operation(summary = "编辑知识库文档信息", description = "需 ROLE_ADMIN 鉴权；支持修改标题、分类、出处、版本及审校状态")
    @PutMapping("/{id}")
    public Result<RagKnowledgeDocVO> updateDoc(
            @PathVariable @Positive(message = "知识库文档 ID 必须为正整数") Long id,
            @Valid @RequestBody UpdateKnowledgeDocDTO dto
    ) {
        Long adminId = SecurityUserContext.getCurrentUserId();
        return Result.ok(knowledgeDocService.updateDoc(adminId, id, dto));
    }

    /**
     * 触发入库或重建指定文档的向量索引
     *
     * @param id 知识库文档主键 ID
     * @return 同步后的知识库文档视图
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Operation(summary = "触发入库或重建向量索引", description = "需 ROLE_ADMIN 鉴权；由后端代理携带内部令牌调用 ai-service 同步索引")
    @PostMapping("/{id}/reindex")
    public Result<RagKnowledgeDocVO> reindexDoc(
            @PathVariable @Positive(message = "知识库文档 ID 必须为正整数") Long id
    ) {
        return Result.ok(knowledgeDocService.reindexDoc(id));
    }

    /**
     * 逻辑删除知识库文档并同步清理向量索引
     *
     * @param id 知识库文档主键 ID
     * @return 空成功响应
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Operation(summary = "删除知识库文档", description = "需 ROLE_ADMIN 鉴权；逻辑删除元数据并通知 ai-service 清理对应向量索引")
    @DeleteMapping("/{id}")
    public Result<Void> deleteDoc(
            @PathVariable @Positive(message = "知识库文档 ID 必须为正整数") Long id
    ) {
        knowledgeDocService.deleteDoc(id);
        return Result.ok();
    }
}
