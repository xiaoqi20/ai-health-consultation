package com.aihealth;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 后端项目启动类
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@EnableScheduling
@SpringBootApplication
public class AiHealthApplication {

    /**
     * 程序主入口，启动 Spring Boot 应用
     *
     * @param args 命令行启动参数
     * @author xiaoqi
     * @date 2026-11-30
     */
    public static void main(String[] args) {
        SpringApplication.run(AiHealthApplication.class, args);
    }
}
