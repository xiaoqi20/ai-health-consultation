package com.aihealth.module.library.controller;

import com.aihealth.common.result.PageVO;
import com.aihealth.common.result.Result;
import com.aihealth.module.library.dto.CreateHealthDocDTO;
import com.aihealth.module.library.service.HealthLibraryService;
import com.aihealth.module.library.vo.FileDownloadPayload;
import com.aihealth.module.library.vo.HealthDocDetailVO;
import com.aihealth.module.library.vo.HealthDocVO;
import com.aihealth.module.library.vo.HealthFileVO;
import com.aihealth.security.SecurityUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 患者端健康资料库接口控制器（/api/app/library/**，全接口强制归属权隔离）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Tag(name = "04. 患者端-健康资料库")
@RestController
@RequestMapping("/api/app/library")
public class AppHealthLibraryController {

    private final HealthLibraryService healthLibraryService;

    public AppHealthLibraryController(HealthLibraryService healthLibraryService) {
        this.healthLibraryService = healthLibraryService;
    }

    /**
     * 分页查询当前登录患者的健康资料列表
     *
     * @param keyword      可选检索关键词
     * @param docType      可选资料类型编码
     * @param recentMonths 可选近几个月筛选（例如 6 表示近半年）
     * @param pageNum      页码，默认 1
     * @param pageSize     每页条数，默认 10
     * @return 分页资料结果
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "分页查询健康资料", description = "需 ROLE_USER 鉴权；支持关键词、资料类型与近半年筛选")
    @GetMapping("/docs")
    public Result<PageVO<HealthDocVO>> listDocs(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "docType", required = false) String docType,
            @RequestParam(value = "recentMonths", required = false) Integer recentMonths,
            @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize
    ) {
        Long userId = SecurityUserContext.getCurrentUserId();
        return Result.ok(healthLibraryService.listDocs(userId, keyword, docType, recentMonths, pageNum, pageSize));
    }

    /**
     * 上传单个健康资料附件（PDF / JPG / PNG，单文件最大 10MB）
     *
     * @param file         multipart 文件字段
     * @param originalName 可选原始文件名
     * @return 上传成功的附件信息
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "上传资料附件", description = "需 ROLE_USER 鉴权；校验魔数头，仅支持 PDF/JPG/PNG 且 <= 10MB")
    @PostMapping(value = "/files/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<HealthFileVO> uploadFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "originalName", required = false) String originalName
    ) {
        Long userId = SecurityUserContext.getCurrentUserId();
        return Result.ok(healthLibraryService.uploadFile(userId, file, originalName));
    }

    /**
     * 新建健康资料记录并绑定已上传附件
     *
     * @param dto 资料元信息与附件 ID 集合
     * @return 创建成功的健康资料记录
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "新建健康资料", description = "需 ROLE_USER 鉴权；校验资料类型、非未来日期与附件本人归属权")
    @PostMapping("/docs")
    public Result<HealthDocVO> createDoc(@Valid @RequestBody CreateHealthDocDTO dto) {
        Long userId = SecurityUserContext.getCurrentUserId();
        return Result.ok(healthLibraryService.createDoc(userId, dto));
    }

    /**
     * 查看单份健康资料详情
     *
     * @param id 资料主键 ID
     * @return 资料详情视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "查看健康资料详情", description = "需 ROLE_USER 鉴权；仅允许资料所有者查看")
    @GetMapping("/docs/{id}")
    public Result<HealthDocDetailVO> getDocDetail(
            @PathVariable @Positive(message = "资料 ID 必须为正整数") Long id
    ) {
        Long userId = SecurityUserContext.getCurrentUserId();
        return Result.ok(healthLibraryService.getDocDetail(userId, id));
    }

    /**
     * 重新触发健康资料的多模态文本解析提取
     *
     * @param id 资料主键 ID
     * @return 更新解析状态后的资料详情视图
     * @author xiaoqi
     * @date 2026-12-15
     */
    @Operation(summary = "重新解析健康资料", description = "需 ROLE_USER 鉴权；触发后台多模态提取，返回最新状态")
    @PostMapping("/docs/{id}/reparse")
    public Result<HealthDocDetailVO> reparseDoc(
            @PathVariable @Positive(message = "资料 ID 必须为正整数") Long id
    ) {
        Long userId = SecurityUserContext.getCurrentUserId();
        return Result.ok(healthLibraryService.reparseDoc(userId, id));
    }

    /**
     * 删除指定健康资料及其关联附件
     *
     * @param id 资料主键 ID
     * @return 空成功响应
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "删除健康资料", description = "需 ROLE_USER 鉴权；仅允许资料所有者删除，并同步清理关联附件")
    @DeleteMapping("/docs/{id}")
    public Result<Void> deleteDoc(
            @PathVariable @Positive(message = "资料 ID 必须为正整数") Long id
    ) {
        Long userId = SecurityUserContext.getCurrentUserId();
        healthLibraryService.deleteDoc(userId, id);
        return Result.ok();
    }

    /**
     * 受 JWT 保护的资料附件流式下载/预览接口
     *
     * @param fileId 附件主键 ID
     * @return 二进制文件流响应
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "鉴权下载资料附件", description = "需 ROLE_USER 鉴权；校验附件归属权并流式返回，防止静态目录裸访问")
    @GetMapping("/files/{fileId}/download")
    public ResponseEntity<Resource> downloadFile(
            @PathVariable @Positive(message = "附件 ID 必须为正整数") Long fileId
    ) {
        Long userId = SecurityUserContext.getCurrentUserId();
        FileDownloadPayload payload = healthLibraryService.downloadFile(userId, fileId);

        ContentDisposition disposition = ContentDisposition.inline()
                .filename(payload.fileName(), StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(payload.mimeType()))
                .contentLength(payload.fileSize())
                .cacheControl(CacheControl.noStore().cachePrivate())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(payload.resource());
    }
}
