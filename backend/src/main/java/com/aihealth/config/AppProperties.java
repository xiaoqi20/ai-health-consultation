package com.aihealth.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 读取 application.yml 里 app.* 下的自定义业务配置
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    /** JWT 令牌相关配置 */
    private Jwt jwt = new Jwt();

    /** 短信验证码相关配置 */
    private Sms sms = new Sms();

    /** 阿里云 OSS 对象存储相关配置 */
    private Oss oss = new Oss();

    /** 本地文件存储相关配置（健康资料库附件等受鉴权保护文件） */
    private Storage storage = new Storage();

    /** AI 服务内部网关与降级配置 */
    private Ai ai = new Ai();

    /** 用药提醒定时扫描与微信订阅配置 */
    private Medication medication = new Medication();

    /** 热点配置两级缓存与 Redis 广播配置 */
    private Cache cache = new Cache();

    /** 微信小程序快捷登录与绑定配置 */
    private Wechat wechat = new Wechat();

    /**
     * JWT 签名密钥和过期时间配置
     *
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Getter
    @Setter
    public static class Jwt {
        /** 用来签名 Token 的密钥（至少 32 个字节） */
        private String secret;
        /** Token 有效时长（秒），默认 7 天 */
        private long expireSeconds = 604800L;
    }

    /**
     * 模拟短信验证码规则配置
     *
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Getter
    @Setter
    public static class Sms {
        /** 验证码有效时长（秒），默认 5 分钟 */
        private int expireSeconds = 300;
        /** 同一个手机号再次发送的等待秒数，默认 60 秒 */
        private int cooldownSeconds = 60;
        /** 最多允许输错几次，默认 5 次 */
        private int maxAttempts = 5;
        /** 本地开发时是否在接口返回值里带上 mockCode 方便调试 */
        private boolean exposeMockCode = true;
        /** 同一手机号每小时最多发送次数，默认 5 次 */
        private int phoneHourLimit = 5;
        /** 同一手机号每天最多发送次数，默认 10 次 */
        private int phoneDayLimit = 10;
        /** 同一客户端 IP 每小时最多发送次数，默认 20 次 */
        private int ipHourLimit = 20;
        /** 同一客户端 IP 每天最多发送次数，默认 50 次 */
        private int ipDayLimit = 50;
    }

    /**
     * 阿里云 OSS 对象存储配置
     *
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Getter
    @Setter
    public static class Oss {
        /** 是否启用阿里云 OSS 上传（本地没配密钥时默认 false） */
        private boolean enabled = false;
        /** OSS 访问端点，例如 https://oss-cn-hangzhou.aliyuncs.com */
        private String endpoint = "https://oss-cn-hangzhou.aliyuncs.com";
        /** OSS 地域 ID，用于 V4 签名，例如 cn-hangzhou */
        private String region = "cn-hangzhou";
        /** 存储空间名称（Bucket） */
        private String bucket = "";
        /** 访问密钥 ID（只从环境变量读取，不能写死） */
        private String accessKeyId = "";
        /** 访问密钥 Secret（只从环境变量读取，不能写死） */
        private String accessKeySecret = "";
        /** 自定义访问域名前缀（可选，没配就按默认 Bucket 域名拼） */
        private String publicBaseUrl = "";
        /** 头像在 Bucket 里的存放目录前缀 */
        private String avatarDir = "avatars";
        /** 单张头像最大字节数，默认 5MB */
        private long maxAvatarSizeBytes = 5242880L;
    }

    /**
     * 本地安全文件存储配置（不暴露公开静态路径，统一走鉴权下载接口）
     *
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Getter
    @Setter
    public static class Storage {
        /** 本地上传文件保存根目录，默认项目下的 uploads */
        private String uploadDir = "uploads";
        /** 健康资料库单个附件最大字节数，默认 10MB */
        private long maxLibraryFileSizeBytes = 10485760L;
    }

    /**
     * AI 服务内部调用与安全降级配置
     *
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Getter
    @Setter
    public static class Ai {
        /** AI 服务内网地址，默认 http://127.0.0.1:8000 */
        private String serviceUrl = "http://127.0.0.1:8000";
        /** 内部鉴权令牌（X-Internal-Token） */
        private String internalToken = "";
        /** 模型提供模式：mock（本地合规模板）/ openai / remote */
        private String provider = "mock";
        /** 连接超时时间（毫秒） */
        private int connectTimeoutMs = 5000;
        /** 读取超时时间（毫秒） */
        private int readTimeoutMs = 30000;
        /** 远程 AI 服务不可达时是否允许降级返回安全参考内容 */
        private boolean fallbackEnabled = true;
        /** 是否启用 AI 问诊流式语音链路（关闭时走整段转写兜底） */
        private boolean voiceStreamEnabled = true;
        /** 是否在新建健康资料后自动触发 AI 文档解析（VLM-OCR 与文本提取） */
        private boolean docParseEnabled = true;
    }

    /**
     * 微信小程序快捷登录与账号绑定配置
     *
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Getter
    @Setter
    public static class Wechat {
        /** 是否开启微信登录本地模拟模式（默认 true，便于离线开发与自动化测试） */
        private boolean mockEnabled = true;
        /** 微信小程序 AppID（关闭模拟模式时必填） */
        private String appId = "";
        /** 微信小程序 AppSecret（关闭模拟模式时必填） */
        private String appSecret = "";
        /** 微信登录凭证校验接口地址 */
        private String code2sessionUrl = "https://api.weixin.qq.com/sns/jscode2session";
    }

    /**
     * 用药提醒扫描与微信订阅消息配置
     *
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Getter
    @Setter
    public static class Medication {
        /** 是否启用定时提醒扫描任务 */
        private boolean remindScanEnabled = true;
        /** 定时扫描间隔（毫秒），默认每 60 秒扫描一次 */
        private long remindScanIntervalMs = 60000L;
        /** 微信服务号或小程序用药提醒模板编号（为空时记录本地模拟提醒） */
        private String wxTemplateId = "";
    }

    /**
     * 热点配置两级缓存（L1 本地快照 + L2 Redis）配置
     *
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Getter
    @Setter
    public static class Cache {
        /** 是否启用 Redis 作为热点配置 L2 缓存及失效广播通道 */
        private boolean redisEnabled = true;
        /** L1 本地不可变快照有效时长（秒），默认 3 分钟 */
        private long l1TtlSeconds = 180L;
        /** L2 Redis 缓存基础有效时长（秒），默认 30 分钟 */
        private long l2TtlSeconds = 1800L;
        /** L2 Redis 缓存过期随机抖动上限（秒），用于防缓存雪崩 */
        private long l2TtlJitterSeconds = 60L;
        /** 多实例 L1 失效同步广播频道名称 */
        private String evictChannel = "aihealth:hotspot:evict";
    }
}
