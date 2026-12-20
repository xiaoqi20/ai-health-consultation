package com.aihealth.security;

import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.Result;
import com.aihealth.config.AppProperties;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import tools.jackson.databind.ObjectMapper;

/**
 * Spring Security 7 安全总配置：关闭 Session，全走无状态 JWT，并隔离患者端和管理端权限
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Configuration
@EnableMethodSecurity
@EnableConfigurationProperties(AppProperties.class)
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final ObjectMapper objectMapper;
    private final boolean swaggerEnabled;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter,
            ObjectMapper objectMapper,
            @Value("${springdoc.swagger-ui.enabled:true}") boolean swaggerEnabled) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.objectMapper = objectMapper;
        this.swaggerEnabled = swaggerEnabled;
    }

    /**
     * 配置整套接口放行白名单、角色权限隔离与未登录/无权限时的 JSON 错误响应
     *
     * @param http Spring Security 配置构建器
     * @return 安全过滤链
     * @throws Exception 配置异常
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // 1、前后端分离用 JWT，不需要 CSRF、Session、表单登录和 Basic 弹窗
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                // 2、配置放行白名单与各端角色要求
                .authorizeHttpRequests(auth -> {
                    auth
                            // SSE 等异步响应完成派发与错误派发沿用首次请求已完成的鉴权结果，避免二次拦截
                            .dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll()
                            .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                            .requestMatchers(HttpMethod.GET, "/api/health/ping").permitAll()
                            .requestMatchers(
                                    HttpMethod.POST,
                                    "/api/app/auth/sms/send",
                                    "/api/app/auth/login/sms",
                                    "/api/app/auth/register",
                                    "/api/app/auth/login/password",
                                    "/api/app/auth/password/reset/verify",
                                    "/api/app/auth/password/reset",
                                    "/api/app/auth/login/wechat",
                                    "/api/app/auth/login/wechat/bind"
                            ).permitAll()
                            .requestMatchers(HttpMethod.GET, "/api/app/auth/agreements").permitAll()
                            .requestMatchers(HttpMethod.POST, "/api/admin/auth/login").permitAll()
                            .requestMatchers("/ws/app/consult/voice/stream").permitAll()
                            // 仅放行内网 AI 服务只读回调 GET 端点，控制器内强制常量时间校验 X-Internal-Token（fail-closed）与档案授权开关
                            .requestMatchers(HttpMethod.GET, "/internal/ai/context/**").permitAll();
                    // 只有开启在线接口文档开关时，才放行 Swagger 页面和 OpenAPI 描述文件
                    if (swaggerEnabled) {
                        auth.requestMatchers(
                                "/swagger-ui.html",
                                "/swagger-ui/**",
                                "/v3/api-docs",
                                "/v3/api-docs/**"
                        ).permitAll();
                    }
                    // 患者端接口必须有 USER 角色，管理端接口必须有 ADMIN 角色，互不串权
                    auth
                            .requestMatchers("/api/app/**").hasRole("USER")
                            .requestMatchers("/api/admin/**").hasRole("ADMIN")
                            .anyRequest().authenticated();
                })
                // 3、没登录返回 40100，角色不对返回 40300，统一写成项目自己的 JSON 格式
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) ->
                                writeJsonError(response, HttpServletResponse.SC_UNAUTHORIZED, ErrorCode.UNAUTHORIZED))
                        .accessDeniedHandler((request, response, accessDeniedException) ->
                                writeJsonError(response, HttpServletResponse.SC_FORBIDDEN, ErrorCode.FORBIDDEN)))
                // 4、把 JWT 验票过滤器插到用户名密码过滤器前面执行
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /**
     * 密码加密器（给管理员账号密码以及后续扩展功能使用）
     *
     * @return BCrypt 加密器
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * 往 HTTP 响应里直接写出统一 JSON 错误结构
     *
     * @param response  HTTP 响应对象
     * @param httpStatus HTTP 状态码（401 或 403）
     * @param errorCode 项目错误码枚举
     * @throws IOException IO 异常
     * @author xiaoqi
     * @date 2026-11-30
     */
    private void writeJsonError(HttpServletResponse response, int httpStatus, ErrorCode errorCode) throws IOException {
        response.setStatus(httpStatus);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(objectMapper.writeValueAsString(Result.fail(errorCode)));
    }
}
