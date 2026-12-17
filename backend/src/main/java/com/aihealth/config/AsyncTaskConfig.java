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

    /**
     * 构造热点缓存失效专用线程池，在写事务提交后异步执行 Redis 淘汰与失效广播
     *
     * @return 热点缓存失效任务执行器
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Bean("hotspotEvictExecutor")
    public Executor hotspotEvictExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(500);
        executor.setThreadNamePrefix("hotspot-evict-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(5);
        // 队列满时回退为调用线程执行，确保缓存失效任务不被丢弃
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }

    /**
     * 构造 AI 文本问诊流式代理线程池：单实例 16 路并发、最多排队 8 个，队列满提前拒绝
     *
     * @return 文本问诊流式任务执行器
     * @author xiaoqi
     * @date 2026-12-16
     */
    @Bean("consultStreamExecutor")
    public Executor consultStreamExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(16);
        executor.setMaxPoolSize(16);
        executor.setQueueCapacity(8);
        executor.setThreadNamePrefix("consult-stream-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return executor;
    }

    /**
     * 构造健康资料多模态解析专用线程池，异步执行病历与化验单提取任务
     *
     * @return 健康资料后台解析任务执行器
     * @author xiaoqi
     * @date 2026-12-15
     */
    @Bean("libraryOcrExecutor")
    public Executor libraryOcrExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("library-ocr-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return executor;
    }
}
