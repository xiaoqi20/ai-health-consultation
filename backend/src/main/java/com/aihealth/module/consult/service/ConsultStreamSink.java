package com.aihealth.module.consult.service;

/**
 * 文本问诊流式输出抽象：隔离业务编排与具体 SSE 传输实现
 *
 * @author xiaoqi
 * @date 2026-12-16
 */
public interface ConsultStreamSink {

    /**
     * 发送业务事件
     *
     * @param name    事件名（meta / stage / delta / done / error）
     * @param payload 事件载荷
     * @author xiaoqi
     * @date 2026-12-16
     */
    void event(String name, Object payload);

    /**
     * 发送心跳注释（不代表业务进度）
     *
     * @param text 注释文本
     * @author xiaoqi
     * @date 2026-12-16
     */
    void comment(String text);

    /**
     * 正常结束连接
     *
     * @author xiaoqi
     * @date 2026-12-16
     */
    void complete();

    /**
     * 注册下游异常断开回调（超时、写失败或未终态完成时触发）
     *
     * @param onAbort 断开处理动作
     * @author xiaoqi
     * @date 2026-12-16
     */
    void onAbort(Runnable onAbort);
}
