package com.aihealth.module.auth.service;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.config.AppProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 微信小程序登录凭证校验客户端：支持本地模拟模式（生成可复现模拟 OpenID）与真实 jscode2session 接口调用
 *
 * @author xiaoqi
 * @date 2026-12-07
 */
@Slf4j
@Component
public class WechatMiniProgramClient {

    private final AppProperties appProperties;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    /**
     * Spring 注入构造方法，构建独立短超时 RestClient 避免与内部 AI 网关混淆
     *
     * @param appProperties 业务配置属性
     * @param objectMapper  Jackson JSON 解析器
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Autowired
    public WechatMiniProgramClient(AppProperties appProperties, ObjectMapper objectMapper) {
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(5000);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    /**
     * 测试专用构造方法，允许注入定制 RestClient（如 MockRestServiceServer）
     *
     * @param appProperties 业务配置属性
     * @param restClient    HTTP 客户端
     * @param objectMapper  Jackson JSON 解析器
     * @author xiaoqi
     * @date 2026-12-07
     */
    WechatMiniProgramClient(AppProperties appProperties, RestClient restClient, ObjectMapper objectMapper) {
        this.appProperties = appProperties;
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    /**
     * 根据小程序登录临时凭证换取微信用户唯一标识
     *
     * @param code 微信小程序 wx.login 返回的临时凭证
     * @return 微信 OpenID（模拟模式返回稳定 mock_openid_ 前缀标识）
     * @author xiaoqi
     * @date 2026-12-07
     */
    public String resolveOpenid(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "微信登录凭证不能为空");
        }
        String trimmedCode = code.trim();
        AppProperties.Wechat wechat = appProperties.getWechat();

        // 1、本地模拟模式：基于 code 计算稳定可复现的 SHA-256 前 16 位模拟标识
        if (wechat.isMockEnabled()) {
            return "mock_openid_" + sha256Hex16(trimmedCode);
        }

        // 2、真实调试/生产模式：校验 AppID 与 AppSecret 后请求微信官方凭证校验接口
        String appId = wechat.getAppId() == null ? "" : wechat.getAppId().trim();
        String appSecret = wechat.getAppSecret() == null ? "" : wechat.getAppSecret().trim();
        if (appId.isEmpty() || appSecret.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "微信小程序登录尚未配置 AppID/AppSecret");
        }

        String url = UriComponentsBuilder.fromUriString(wechat.getCode2sessionUrl())
                .queryParam("appid", appId)
                .queryParam("secret", appSecret)
                .queryParam("js_code", trimmedCode)
                .queryParam("grant_type", "authorization_code")
                .build(true)
                .toUriString();

        try {
            // 微信接口常返回 text/plain 类型 JSON，统一按文本接收后再反序列化
            String rawBody = restClient.get().uri(url).retrieve().body(String.class);
            if (rawBody == null || rawBody.isBlank()) {
                throw new BusinessException(ErrorCode.INTERNAL_ERROR, "微信登录服务返回为空，请稍后重试");
            }
            JsonNode root = objectMapper.readTree(rawBody);
            int errCode = root.path("errcode").asInt(0);
            if (errCode != 0) {
                log.warn("微信登录凭证校验失败，errcode={}", errCode);
                throw new BusinessException(ErrorCode.BAD_REQUEST, "微信登录授权无效或已过期，请重试");
            }
            String openid = root.path("openid").asString("");
            if (openid == null || openid.isBlank()) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "未获取到微信身份标识，请重试");
            }
            return openid.trim();
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("调用微信登录凭证校验接口异常，原因={}", ex.getMessage());
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "微信登录服务暂不可用，请稍后重试");
        }
    }

    private static String sha256Hex16(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, 16);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("缺少 SHA-256 摘要算法", ex);
        }
    }
}
