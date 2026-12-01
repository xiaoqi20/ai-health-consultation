package com.aihealth.config;

import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * 本地跨域配置，允许本机启动的小程序 H5 和管理后台调后端接口
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Configuration
public class CorsConfig {

    /**
     * 配置允许跨域的来源地址和请求方式
     *
     * @return CORS 配置源
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        // 1、设置允许本机端口访问、常用请求方法和任意请求头
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(List.of("http://localhost:*", "http://127.0.0.1:*"));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        // 2、把规则应用到所有接口路径
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
