package com.aihealth.module.consult.client;

import java.io.BufferedReader;

/**
 * AI 文本流式问诊上游网关：建立至 ai-service 的 SSE 连接并按帧读取
 *
 * @author xiaoqi
 * @date 2026-12-16
 */
public interface ConsultStreamGateway {

    /**
     * 打开内部流式问诊连接（阻塞直至响应头返回）
     *
     * @param request 内部网关请求
     * @return 上游流式响应
     * @throws Exception 连接或响应异常
     * @author xiaoqi
     * @date 2026-12-16
     */
    UpstreamStream open(AiConsultGatewayRequest request) throws Exception;

    /**
     * 上游流式响应句柄
     *
     * @author xiaoqi
     * @date 2026-12-16
     */
    interface UpstreamStream extends AutoCloseable {

        /**
         * 上游 HTTP 状态码
         *
         * @return 状态码
         * @author xiaoqi
         * @date 2026-12-16
         */
        int statusCode();

        /**
         * 上游响应内容类型
         *
         * @return 内容类型
         * @author xiaoqi
         * @date 2026-12-16
         */
        String contentType();

        /**
         * 按行读取 SSE 响应体
         *
         * @return UTF-8 字符行读取器
         * @author xiaoqi
         * @date 2026-12-16
         */
        BufferedReader reader();

        /**
         * 关闭上游连接并释放资源
         *
         * @author xiaoqi
         * @date 2026-12-16
         */
        @Override
        void close();
    }
}
