package com.aihealth.common.controller;

import com.aihealth.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 服务健康探针接口，用来检查后端是不是正常启动了
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Tag(name = "00. 系统探针")
@RestController
@RequestMapping("/api/health")
public class HealthPingController {

    /**
     * 返回 pong，表示服务可以正常访问
     *
     * @return 统一响应结果
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Operation(summary = "服务存活检查", description = "无需鉴权，返回 pong 表示后端服务运行正常")
    @GetMapping("/ping")
    public Result<String> ping() {
        return Result.ok("pong");
    }
}
