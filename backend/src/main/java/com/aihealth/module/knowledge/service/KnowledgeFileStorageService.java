package com.aihealth.module.knowledge.service;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.config.AppProperties;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 知识库原始文档本地受保护存储服务（校验格式与体积后落盘，禁止暴露公开静态目录）
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@Slf4j
@Service
public class KnowledgeFileStorageService {

    /** 日期目录格式 */
    private static final DateTimeFormatter DATE_DIR_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;

    /** 知识库子目录名称 */
    private static final String KNOWLEDGE_SCOPE_DIR = "knowledge";

    /** 支持的文本编码候选列表 */
    private static final List<Charset> TEXT_CHARSETS = List.of(
            StandardCharsets.UTF_8,
            Charset.forName("GB18030")
    );

    private final AppProperties appProperties;

    public KnowledgeFileStorageService(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    /**
     * 校验并保存医学知识库文档到本地受保护目录
     *
     * @param file 上传的文档文件流
     * @return 落盘成功后的文件元数据
     * @author xiaoqi
     * @date 2026-12-05
     */
    public StoredKnowledgeFile storeKnowledgeFile(MultipartFile file) {
        // 1、校验文件非空且不超过配置大小上限（默认 10MB）
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择需要上传的知识库文档");
        }
        long maxBytes = appProperties.getStorage().getMaxLibraryFileSizeBytes();
        if (file.getSize() > maxBytes) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "单个知识库文档大小不能超过 10MB");
        }

        // 2、读取字节内容并清洗原始文件名，识别允许的文档格式（PDF / TXT / MD）
        byte[] content = readBytes(file);
        if (content.length == 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "上传的知识库文档内容为空");
        }
        if (content.length > maxBytes) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "单个知识库文档大小不能超过 10MB");
        }

        String safeOriginalName = sanitizeOriginalName(file.getOriginalFilename());
        String fileExt = extractSupportedExtension(safeOriginalName);
        validateFileContent(fileExt, content);

        // 3、生成基于 UUID 的安全相对存储路径并校验未越出根目录
        String datePart = LocalDate.now().format(DATE_DIR_FORMAT);
        String randomName = UUID.randomUUID().toString().replace("-", "");
        String storageKey = KNOWLEDGE_SCOPE_DIR + "/" + datePart + "/" + randomName + "." + fileExt;
        Path targetPath = resolveAbsolutePath(storageKey);

        // 4、写入本地受保护目录
        try {
            Path parent = targetPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(targetPath, content);
        } catch (IOException ex) {
            log.error("保存知识库文档到本地目录失败: key={}, reason={}", storageKey, ex.getMessage());
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "保存知识库文档失败，请稍后重试");
        }

        return new StoredKnowledgeFile(safeOriginalName, storageKey, fileExt, content.length);
    }

    /**
     * 解析相对存储路径为规范化的本地绝对路径，并防路径穿越校验
     *
     * @param storageKey 相对存储路径
     * @return 本地规范化绝对路径
     * @author xiaoqi
     * @date 2026-12-05
     */
    public Path resolveAbsolutePath(String storageKey) {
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

    /**
     * 检查目标存储文件是否存在且为可读常规文件
     *
     * @param storageKey 相对存储路径
     * @return true 表示文件存在
     * @author xiaoqi
     * @date 2026-12-05
     */
    public boolean exists(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            return false;
        }
        try {
            Path resolved = resolveAbsolutePath(storageKey);
            return Files.exists(resolved) && Files.isRegularFile(resolved);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /**
     * 尽力删除本地磁盘文件（异常时仅记录日志，不阻断上层流程）
     *
     * @param storageKey 相对存储路径
     * @author xiaoqi
     * @date 2026-12-05
     */
    public void deleteQuietly(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            return;
        }
        try {
            Path resolved = resolveAbsolutePath(storageKey);
            Files.deleteIfExists(resolved);
        } catch (Exception ex) {
            log.warn("清理知识库物理文件失败: key={}, reason={}", storageKey, ex.getMessage());
        }
    }

    /**
     * 从上传文件读取字节数组
     *
     * @param file 上传文件对象
     * @return 文件原始字节内容
     * @author xiaoqi
     * @date 2026-12-05
     */
    private byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "无法读取上传的知识库文档内容");
        }
    }

    /**
     * 清洗原始文件名，剥离路径片段、上级目录跳转符与控制字符
     *
     * @param rawName 客户端传入的原始文件名
     * @return 清洗后的安全文件名
     * @author xiaoqi
     * @date 2026-12-05
     */
    private String sanitizeOriginalName(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "文档文件名不能为空");
        }
        String normalized = rawName.trim().replace("\\", "/");
        int slashIdx = normalized.lastIndexOf('/');
        String baseName = slashIdx >= 0 ? normalized.substring(slashIdx + 1) : normalized;
        String cleaned = baseName.replaceAll("[\\r\\n\\t\\p{Cntrl}]", "")
                .replace("..", "")
                .trim();
        if (cleaned.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "文档文件名不合法");
        }
        return cleaned.length() > 200 ? cleaned.substring(0, 200) : cleaned;
    }

    /**
     * 提取并校验扩展名白名单（仅允许 pdf / txt / md）
     *
     * @param fileName 清洗后的文件名
     * @return 小写扩展名
     * @author xiaoqi
     * @date 2026-12-05
     */
    private String extractSupportedExtension(String fileName) {
        int dotIdx = fileName.lastIndexOf('.');
        if (dotIdx < 0 || dotIdx == fileName.length() - 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "仅支持上传 PDF、TXT 或 MD 格式文档");
        }
        String ext = fileName.substring(dotIdx + 1).toLowerCase(Locale.ROOT);
        if (!"pdf".equals(ext) && !"txt".equals(ext) && !"md".equals(ext)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "仅支持上传 PDF、TXT 或 MD 格式文档");
        }
        return ext;
    }

    /**
     * 根据扩展名校验文件头部魔数或文本编码合法性，拦截伪造后缀的二进制文件
     *
     * @param fileExt 校验后的文件扩展名
     * @param content 文件字节内容
     * @author xiaoqi
     * @date 2026-12-05
     */
    private void validateFileContent(String fileExt, byte[] content) {
        if ("pdf".equals(fileExt)) {
            boolean validPdf = content.length >= 5
                    && content[0] == 0x25
                    && content[1] == 0x50
                    && content[2] == 0x44
                    && content[3] == 0x46
                    && content[4] == 0x2D;
            if (!validPdf) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "PDF 文件格式无效，请上传真实的 PDF 文档");
            }
            return;
        }

        // 1、文本类文档严禁携带 NUL 空字节，防止二进制文件伪装 .txt/.md
        for (byte b : content) {
            if (b == 0x00) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "文本文档内容非法，请上传纯文本或 Markdown 文件");
            }
        }

        // 2、尝试使用 UTF-8 或 GB18030 严格解码并校验包含非空白内容
        String decoded = decodeSupportedText(content);
        if (decoded == null || decoded.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "文档有效正文内容不能为空");
        }
    }

    /**
     * 按 UTF-8 / GB18030 严格模式解码文本字节，全部失败则返回 null
     *
     * @param content 文件字节内容
     * @return 解码成功后的文本或 null
     * @author xiaoqi
     * @date 2026-12-05
     */
    private String decodeSupportedText(byte[] content) {
        for (Charset charset : TEXT_CHARSETS) {
            try {
                return charset.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(content))
                        .toString();
            } catch (CharacterCodingException ignored) {
                // 尝试下一种编码
            }
        }
        return null;
    }

    /**
     * 知识库文档落盘结果元数据
     *
     * @param originalName 清洗后的原始文件名
     * @param storageKey   受保护目录中的相对存储路径
     * @param fileExt      文档格式扩展名（pdf / txt / md）
     * @param fileSize     文件字节大小
     * @author xiaoqi
     * @date 2026-12-05
     */
    public record StoredKnowledgeFile(
            String originalName,
            String storageKey,
            String fileExt,
            long fileSize
    ) {
    }
}
