package com.aihealth.config;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 异步后台任务线程池配置（承载知识库文档切分与向量入库等耗时操作，避免阻塞 HTTP 请求）
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@Configuration
public class AsyncTaskConfig {

    /**
     * 构造知识库向量化入库专用线程池，使用 AbortPolicy 防止队列满时退化阻塞 Web 线程
     *
     * @return 知识库异步入库任务执行器
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Bean("knowledgeIndexExecutor")
    public Executor knowledgeIndexExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("knowledge-index-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return executor;
    }
}
