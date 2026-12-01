package com.aihealth.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 配置类（单独在这里扫 Mapper，不写在启动类上，避免跑接口测试时报错）
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Configuration
@MapperScan("com.aihealth.module.*.mapper")
public class MyBatisPlusConfig {

    /**
     * 挂载 MyBatis-Plus 分页插件，使用 MySQL 方言
     *
     * @return 拦截器实例
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        return interceptor;
    }
}
