package com.aihealth.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 每次请求都会经过的 JWT 验票过滤器，负责把请求头里的 Token 转成当前登录状态
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtTokenProvider jwtTokenProvider;
    private final TokenBlacklistStore tokenBlacklistStore;

    public JwtAuthenticationFilter(
            JwtTokenProvider jwtTokenProvider,
            TokenBlacklistStore tokenBlacklistStore) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.tokenBlacklistStore = tokenBlacklistStore;
    }

    /**
     * 检查请求头里的 Token，有效就把用户身份放进 Spring Security 上下文
     *
     * @param request     HTTP 请求
     * @param response    HTTP 响应
     * @param filterChain 过滤器链
     * @throws ServletException Servlet 异常
     * @throws IOException      IO 异常
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        // 1、从 Authorization 请求头里截出 Bearer 后面的 Token 字符串
        String token = resolveBearerToken(request.getHeader(HttpHeaders.AUTHORIZATION));
        // 2、只有当 Token 不为空、没在退出黑名单里、且当前还没登录时才去解析
        if (token != null && !tokenBlacklistStore.isRevoked(token)
                && SecurityContextHolder.getContext().getAuthentication() == null) {
            Optional<LoginUser> parsed = jwtTokenProvider.parseToken(token);
            // 3、解析成功后，把用户 ID 和角色权限塞进安全上下文，后面的 Controller 就能直接拿到
            if (parsed.isPresent()) {
                LoginUser loginUser = parsed.get();
                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(
                                loginUser,
                                null,
                                List.of(new SimpleGrantedAuthority(loginUser.role())));
                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }
        // 4、放行给下一个过滤器（没登录但访问受保护接口时，后面的保安会拦截并返回 401）
        filterChain.doFilter(request, response);
    }

    /**
     * 从 "Bearer xxx" 格式的请求头里提取纯 Token 内容
     *
     * @param authorizationHeader Authorization 请求头原文
     * @return 纯 Token 字符串，格式不对返回 null
     * @author xiaoqi
     * @date 2026-11-30
     */
    public static String resolveBearerToken(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith(BEARER_PREFIX)) {
            return null;
        }
        String token = authorizationHeader.substring(BEARER_PREFIX.length()).trim();
        return token.isEmpty() ? null : token;
    }
}
