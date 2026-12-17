package com.aihealth.module.consult.service;

import com.aihealth.module.consult.dto.ConsultAskDTO;
import com.aihealth.module.consult.dto.ConsultCancelDTO;
import com.aihealth.module.consult.vo.ConsultCancelVO;

/**
 * 患者端 AI 文本问诊流式服务
 *
 * @author xiaoqi
 * @date 2026-12-16
 */
public interface ConsultStreamService {

    /**
     * 启动一次文本问诊流式输出（建流前校验失败直接抛出业务异常）
     *
     * @param currentUserId 当前登录用户 ID
     * @param dto           提问请求参数
     * @param sink          流式输出通道
     * @author xiaoqi
     * @date 2026-12-16
     */
    void startStream(Long currentUserId, ConsultAskDTO dto, ConsultStreamSink sink);

    /**
     * 停止本人指定的生成请求（重复取消安全）
     *
     * @param currentUserId 当前登录用户 ID
     * @param dto           取消请求参数
     * @return 停止后的请求终态
     * @author xiaoqi
     * @date 2026-12-16
     */
    ConsultCancelVO cancel(Long currentUserId, ConsultCancelDTO dto);
}
