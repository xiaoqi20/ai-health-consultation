package com.aihealth.common.oss;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.config.AppProperties;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

/**
 * 阿里云 OSS 头像上传服务单元测试
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
class AliyunOssServiceTest {

    private AppProperties appProperties;
    private AliyunOssService aliyunOssService;

    @BeforeEach
    void setUp() {
        appProperties = new AppProperties();
        aliyunOssService = new AliyunOssService(appProperties);
    }

    @Test
    @DisplayName("空文件上传时应拦截并提示选择头像图片")
    void shouldRejectEmptyFile() {
        MockMultipartFile emptyFile = new MockMultipartFile(
                "file", "empty.png", "image/png", new byte[0]);

        assertThatThrownBy(() -> aliyunOssService.uploadAvatar(10L, emptyFile))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("请选择需要上传的头像图片");
    }

    @Test
    @DisplayName("图片超过 5MB 时应拦截并提示大小限制")
    void shouldRejectOversizedFile() {
        byte[] bigBytes = new byte[5 * 1024 * 1024 + 1];
        MockMultipartFile bigFile = new MockMultipartFile(
                "file", "big.png", "image/png", bigBytes);

        assertThatThrownBy(() -> aliyunOssService.uploadAvatar(10L, bigFile))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("5MB");
    }

    @Test
    @DisplayName("非图片内容改后缀上传时应被文件头魔数校验拦截")
    void shouldRejectDisguisedTextFile() {
        byte[] fakeBytes = "not-a-real-image-content".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile fakeFile = new MockMultipartFile(
                "file", "fake.jpg", "image/jpeg", fakeBytes);

        assertThatThrownBy(() -> aliyunOssService.uploadAvatar(10L, fakeFile))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("JPG、PNG 或 WEBP");
    }

    @Test
    @DisplayName("未开启 OSS 开关时应提示先在 .env 中开启并配置")
    void shouldRejectWhenOssDisabled() {
        MockMultipartFile pngFile = createMinimalPngFile();
        appProperties.getOss().setEnabled(false);

        assertThatThrownBy(() -> aliyunOssService.uploadAvatar(10L, pngFile))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("未开启");
    }

    @Test
    @DisplayName("开启 OSS 但缺少 Bucket 或密钥配置时应提示配置不完整")
    void shouldRejectWhenOssConfigIncomplete() {
        MockMultipartFile pngFile = createMinimalPngFile();
        appProperties.getOss().setEnabled(true);
        appProperties.getOss().setEndpoint("https://oss-cn-hangzhou.aliyuncs.com");
        appProperties.getOss().setRegion("cn-hangzhou");
        appProperties.getOss().setBucket("");

        assertThatThrownBy(() -> aliyunOssService.uploadAvatar(10L, pngFile))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("配置不完整");
    }

    @Test
    @DisplayName("未配置自定义域名时应按默认 Bucket 域名格式拼接访问地址")
    void shouldBuildDefaultBucketUrl() {
        appProperties.getOss().setEndpoint("https://oss-cn-hangzhou.aliyuncs.com");
        appProperties.getOss().setBucket("demo-health-bucket");
        appProperties.getOss().setPublicBaseUrl("");

        String url = aliyunOssService.buildAccessUrl("avatars/10/20261201/abc.png");

        assertThat(url).isEqualTo("https://demo-health-bucket.oss-cn-hangzhou.aliyuncs.com/avatars/10/20261201/abc.png");
    }

    @Test
    @DisplayName("配置自定义域名时应去除末尾多余斜杠后拼接访问地址")
    void shouldBuildCustomDomainUrlWithoutExtraSlash() {
        appProperties.getOss().setPublicBaseUrl("https://cdn.example.com///");

        String url = aliyunOssService.buildAccessUrl("avatars/10/20261201/abc.png");

        assertThat(url).isEqualTo("https://cdn.example.com/avatars/10/20261201/abc.png");
    }

    @Test
    @DisplayName("自定义域名未填写协议头时应自动补全 https:// 前缀")
    void shouldPrependHttpsWhenCustomDomainMissingScheme() {
        appProperties.getOss().setPublicBaseUrl("ai-health-one.oss-cn-beijing.aliyuncs.com/");

        String url = aliyunOssService.buildAccessUrl("avatars/3/20261201/demo.png");

        assertThat(url).isEqualTo("https://ai-health-one.oss-cn-beijing.aliyuncs.com/avatars/3/20261201/demo.png");
    }

    private MockMultipartFile createMinimalPngFile() {
        byte[] pngHeader = new byte[] {
                (byte) 0x89, 0x50, 0x4E, 0x47,
                0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D
        };
        return new MockMultipartFile("file", "avatar.png", "image/png", pngHeader);
    }
}
