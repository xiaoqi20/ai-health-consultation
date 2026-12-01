package com.aihealth.common.oss;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.config.AppProperties;
import com.aliyun.oss.ClientBuilderConfiguration;
import com.aliyun.oss.ClientException;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.OSSException;
import com.aliyun.oss.common.auth.CredentialsProviderFactory;
import com.aliyun.oss.common.comm.SignVersion;
import com.aliyun.oss.model.ObjectMetadata;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 阿里云 OSS 头像上传服务，负责图片格式检查与文件上传
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Slf4j
@Service
public class AliyunOssService {

    private static final DateTimeFormatter DATE_DIR_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;

    private final AppProperties appProperties;

    public AliyunOssService(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    /**
     * 校验头像图片并上传到阿里云 OSS，返回可直接访问的图片地址
     *
     * @param userId 当前登录用户 ID
     * @param file   前端传来的图片文件
     * @return 上传成功后的图片访问 URL
     * @author xiaoqi
     * @date 2026-12-01
     */
    public String uploadAvatar(Long userId, MultipartFile file) {
        // 1、检查文件不能为空，且大小不能超过限制（默认 5MB）
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择需要上传的头像图片");
        }
        AppProperties.Oss ossConfig = appProperties.getOss();
        if (file.getSize() > ossConfig.getMaxAvatarSizeBytes()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "头像图片大小不能超过 5MB");
        }

        // 2、读取图片字节并按文件头魔数识别真实格式，防止拿非图片文件改后缀冒充
        byte[] content = readBytes(file);
        ImageSpec imageSpec = detectImageType(content);

        // 3、确认系统已经开启 OSS 并配齐了桶名和密钥信息
        validateOssConfigured(ossConfig);

        // 4、按 目录/用户ID/日期/随机UUID.扩展名 拼出唯一存储路径，避免重名覆盖
        String objectKey = buildObjectKey(ossConfig.getAvatarDir(), userId, imageSpec.extension());

        // 5、创建阿里云 OSS 客户端上传文件流，用完后安全关闭客户端并拼出访问链接
        ClientBuilderConfiguration clientConfig = new ClientBuilderConfiguration();
        clientConfig.setSignatureVersion(SignVersion.V4);

        OSS ossClient = OSSClientBuilder.create()
                .endpoint(ossConfig.getEndpoint().trim())
                .region(ossConfig.getRegion().trim())
                .credentialsProvider(CredentialsProviderFactory.newDefaultCredentialProvider(
                        ossConfig.getAccessKeyId().trim(),
                        ossConfig.getAccessKeySecret().trim()))
                .clientConfiguration(clientConfig)
                .build();

        try (ByteArrayInputStream inputStream = new ByteArrayInputStream(content)) {
            ObjectMetadata metadata = new ObjectMetadata();
            metadata.setContentType(imageSpec.mimeType());
            metadata.setContentLength(content.length);
            ossClient.putObject(ossConfig.getBucket().trim(), objectKey, inputStream, metadata);
            return buildAccessUrl(objectKey);
        } catch (OSSException ex) {
            log.error("阿里云 OSS 服务端异常: code={}, requestId={}", ex.getErrorCode(), ex.getRequestId());
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "头像上传云存储失败，请稍后重试");
        } catch (ClientException ex) {
            log.error("阿里云 OSS 客户端连接异常: {}", ex.getErrorMessage());
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "连接云存储服务失败，请检查网络或配置");
        } catch (IOException ex) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "读取上传头像内容失败");
        } finally {
            ossClient.shutdown();
        }
    }

    /**
     * 根据对象存储路径拼出最终可访问的头像 URL
     *
     * @param objectKey 对象在 Bucket 内的相对路径
     * @return 完整的公开访问地址
     * @author xiaoqi
     * @date 2026-12-01
     */
    public String buildAccessUrl(String objectKey) {
        AppProperties.Oss ossConfig = appProperties.getOss();
        String customBase = ossConfig.getPublicBaseUrl();
        // 1、如果配了自定义绑定域名，自动补全 https:// 前缀（避免前端当成相对路径）并拼接访问地址
        if (customBase != null && !customBase.isBlank()) {
            String normalizedBase = customBase.trim().replaceAll("/+$", "");
            if (!hasHttpScheme(normalizedBase)) {
                normalizedBase = "https://" + normalizedBase;
            }
            return normalizedBase + "/" + objectKey;
        }
        // 2、没配自定义域名时，统一保证 endpoint 带协议头后再解析出主机名拼出 https://{bucket}.{endpointHost}/{objectKey}
        String rawEndpoint = ossConfig.getEndpoint().trim();
        String endpointWithScheme = hasHttpScheme(rawEndpoint) ? rawEndpoint : "https://" + rawEndpoint;
        URI endpointUri = URI.create(endpointWithScheme);
        String scheme = endpointUri.getScheme() == null ? "https" : endpointUri.getScheme();
        String host = endpointUri.getHost() != null ? endpointUri.getHost() : rawEndpoint.replaceAll("/+$", "");
        return scheme + "://" + ossConfig.getBucket().trim() + "." + host + "/" + objectKey;
    }

    private boolean hasHttpScheme(String url) {
        String lower = url.toLowerCase();
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    /**
     * 校验 OSS 开关和必要配置项是否已经填写完整
     *
     * @param ossConfig OSS 配置对象
     * @author xiaoqi
     * @date 2026-12-01
     */
    private void validateOssConfigured(AppProperties.Oss ossConfig) {
        if (!ossConfig.isEnabled()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "阿里云 OSS 上传未开启，请在 .env 中设置 OSS_ENABLED=true 并配置密钥");
        }
        if (isBlank(ossConfig.getEndpoint()) || isBlank(ossConfig.getRegion())
                || isBlank(ossConfig.getBucket()) || isBlank(ossConfig.getAccessKeyId())
                || isBlank(ossConfig.getAccessKeySecret())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "阿里云 OSS 配置不完整，请先在 .env 中补全 Bucket 与密钥");
        }
    }

    private byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "无法读取上传的图片文件");
        }
    }

    private String buildObjectKey(String avatarDir, Long userId, String extension) {
        String prefix = isBlank(avatarDir) ? "avatars" : avatarDir.trim().replaceAll("^/+|/+$", "");
        String datePart = LocalDate.now().format(DATE_DIR_FORMAT);
        String randomName = UUID.randomUUID().toString().replace("-", "");
        return prefix + "/" + userId + "/" + datePart + "/" + randomName + "." + extension;
    }

    /**
     * 通过文件头部魔数识别 JPG / PNG / WEBP 图片类型
     *
     * @param bytes 图片字节数组
     * @return 识别出的扩展名与 MIME 类型
     * @author xiaoqi
     * @date 2026-12-01
     */
    private ImageSpec detectImageType(byte[] bytes) {
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return new ImageSpec("jpg", "image/jpeg");
        }
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47
                && bytes[4] == 0x0D && bytes[5] == 0x0A && bytes[6] == 0x1A && bytes[7] == 0x0A) {
            return new ImageSpec("png", "image/png");
        }
        if (bytes.length >= 12
                && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return new ImageSpec("webp", "image/webp");
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "仅支持上传 JPG、PNG 或 WEBP 格式的头像图片");
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private record ImageSpec(String extension, String mimeType) {
    }
}
