package com.aihealth.module.library.service;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.config.AppProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 本地受保护文件存储服务（仅通过鉴权下载接口读取，禁止暴露公开静态目录）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Slf4j
@Service
public class LocalFileStorageService {

    private static final DateTimeFormatter DATE_DIR_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;

    private final AppProperties appProperties;

    public LocalFileStorageService(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    /**
     * 校验并保存健康资料库附件到本地目录，返回落盘后的元数据
     *
     * @param userId       当前用户 ID
     * @param file         上传文件流
     * @param originalName 可选客户端传入的原始文件名
     * @return 存储结果元数据
     * @author xiaoqi
     * @date 2026-12-01
     */
    public StoredFileMeta storeLibraryFile(Long userId, MultipartFile file, String originalName) {
        return storeScopedFile("library", userId, file, originalName);
    }

    /**
     * 校验并保存 AI 问诊临时附件到本地目录，返回落盘后的元数据
     *
     * @param userId       当前用户 ID
     * @param file         上传文件流
     * @param originalName 可选客户端传入的原始文件名
     * @return 存储结果元数据
     * @author xiaoqi
     * @date 2026-12-01
     */
    public StoredFileMeta storeConsultTempFile(Long userId, MultipartFile file, String originalName) {
        return storeScopedFile("consult", userId, file, originalName);
    }

    private StoredFileMeta storeScopedFile(String scopeDir, Long userId, MultipartFile file, String originalName) {
        // 1、检查文件非空且大小不超过配置的上限（默认 10MB）
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择需要上传的文件");
        }
        long maxBytes = appProperties.getStorage().getMaxLibraryFileSizeBytes();
        if (file.getSize() > maxBytes) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "单个文件大小不能超过 10MB");
        }

        // 2、读取文件字节，通过文件头魔数识别真实格式（仅允许 PDF / JPG / PNG）
        byte[] content = readBytes(file);
        if (content.length == 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "上传的文件内容为空");
        }
        if (content.length > maxBytes) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "单个文件大小不能超过 10MB");
        }
        FileTypeSpec spec = detectLibraryFileType(content);

        // 3、清洗原始文件名，防止路径穿越与特殊控制字符
        String candidateName = (originalName != null && !originalName.isBlank())
                ? originalName
                : file.getOriginalFilename();
        String safeOriginalName = sanitizeOriginalName(candidateName, spec.extension());

        // 4、生成 UUID 相对存储路径，并校验绝对路径严格落在根目录内
        String datePart = LocalDate.now().format(DATE_DIR_FORMAT);
        String randomName = UUID.randomUUID().toString().replace("-", "");
        String storageKey = scopeDir + "/" + userId + "/" + datePart + "/" + randomName + "." + spec.extension();
        Path targetPath = resolveSafePath(storageKey);

        // 5、创建目录并写入磁盘文件
        try {
            Path parent = targetPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(targetPath, content);
        } catch (IOException ex) {
            log.error("保存资料文件到本地磁盘失败: key={}, err={}", storageKey, ex.getMessage());
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "保存附件失败，请稍后重试");
        }

        return new StoredFileMeta(
                safeOriginalName,
                storageKey,
                spec.extension(),
                spec.mimeType(),
                content.length
        );
    }

    /**
     * 按相对 storageKey 安全加载本地磁盘文件资源
     *
     * @param storageKey 相对存储路径
     * @return 可读文件资源
     * @author xiaoqi
     * @date 2026-12-01
     */
    public Resource loadAsResource(String storageKey) {
        Path path = resolveSafePath(storageKey);
        if (!Files.exists(path) || !Files.isRegularFile(path)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "附件文件不存在或已被清理");
        }
        return new FileSystemResource(path);
    }

    /**
     * 尽力清理本地物理文件（失败只记日志，不中断主流程）
     *
     * @param storageKey 相对存储路径
     * @author xiaoqi
     * @date 2026-12-01
     */
    public void deleteQuietly(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            return;
        }
        try {
            Path path = resolveSafePath(storageKey);
            Files.deleteIfExists(path);
        } catch (Exception ex) {
            log.warn("清理本地物理附件失败: key={}, reason={}", storageKey, ex.getMessage());
        }
    }

    private Path resolveSafePath(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "非法的文件存储路径");
        }
        Path baseDir = Paths.get(appProperties.getStorage().getUploadDir()).toAbsolutePath().normalize();
        Path resolved = baseDir.resolve(storageKey).normalize();
        if (!resolved.startsWith(baseDir)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "非法的文件路径访问");
        }
        return resolved;
    }

    private byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "无法读取上传的文件内容");
        }
    }

    private String sanitizeOriginalName(String rawName, String fallbackExt) {
        if (rawName == null || rawName.isBlank()) {
            return "document." + fallbackExt;
        }
        // 只保留最后一段文件名，剥离路径分隔符与控制字符
        String trimmed = rawName.trim().replace("\\", "/");
        int slashIdx = trimmed.lastIndexOf('/');
        String baseName = slashIdx >= 0 ? trimmed.substring(slashIdx + 1) : trimmed;
        String cleaned = baseName.replaceAll("[\\r\\n\\t\\p{Cntrl}]", "")
                .replace("..", "")
                .trim();
        if (cleaned.isEmpty()) {
            return "document." + fallbackExt;
        }
        return cleaned.length() > 200 ? cleaned.substring(0, 200) : cleaned;
    }

    /**
     * 通过文件头部魔数识别 PDF / JPG / PNG 文件类型，防止伪造后缀上传
     *
     * @param bytes 文件字节内容
     * @return 识别出的标准扩展名和 MIME 类型
     * @author xiaoqi
     * @date 2026-12-01
     */
    private FileTypeSpec detectLibraryFileType(byte[] bytes) {
        // PDF: %PDF- (25 50 44 46 2D)
        if (bytes.length >= 5
                && bytes[0] == 0x25
                && bytes[1] == 0x50
                && bytes[2] == 0x44
                && bytes[3] == 0x46
                && bytes[4] == 0x2D) {
            return new FileTypeSpec("pdf", "application/pdf");
        }
        // JPEG: FF D8 FF
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return new FileTypeSpec("jpg", "image/jpeg");
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4E
                && bytes[3] == 0x47
                && bytes[4] == 0x0D
                && bytes[5] == 0x0A
                && bytes[6] == 0x1A
                && bytes[7] == 0x0A) {
            return new FileTypeSpec("png", "image/png");
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "仅支持上传真实的 PDF、JPG 或 PNG 文件");
    }

    /** 识别出的文件格式规格 */
    private record FileTypeSpec(String extension, String mimeType) {
    }

    /** 落盘成功后的存储元数据 */
    public record StoredFileMeta(
            String originalName,
            String storageKey,
            String fileExt,
            String mimeType,
            long fileSize
    ) {
    }
}
