package com.aihealth.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger / OpenAPI 在线文档配置，开启页面右上角的 Token 登录调试功能
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Configuration
public class OpenApiConfig {

    private static final String BEARER_SCHEME_NAME = "BearerAuth";

    /**
     * 组装在线文档的标题说明和全局 JWT 认证方式
     *
     * @return OpenAPI 配置对象
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Bean
    public OpenAPI aiHealthOpenAPI() {
        // 1、设置文档标题、版本号和使用提示
        // 2、挂上名为 BearerAuth 的请求头认证，方便点 Authorize 按钮直接填 Token 测接口
        return new OpenAPI()
                .info(new Info()
                        .title("AI 健康问诊系统 · 业务后端接口文档")
                        .version("v0.1.0")
                        .description("涵盖患者端（/api/app/**）与管理端（/api/admin/**）业务接口；"
                                + "调试需鉴权接口时，请先调用登录接口获取 token，点击右上角 Authorize 粘贴 token 即可。"))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME_NAME))
                .components(new Components()
                        .addSecuritySchemes(BEARER_SCHEME_NAME, new SecurityScheme()
                                .name(BEARER_SCHEME_NAME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("直接粘贴登录返回的 JWT Token（无需手动加 Bearer 前缀）")));
    }
}
