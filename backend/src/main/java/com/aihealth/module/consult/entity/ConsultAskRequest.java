package com.aihealth.module.consult.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI 文本问诊幂等请求记录实体（每个「用户 + 请求标识」唯一一行）
 *
 * @author xiaoqi
 * @date 2026-12-16
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("consult_ask_request")
public class ConsultAskRequest {

    /** 请求记录主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 患者用户 ID */
    private Long userId;

    /** 客户端本次提问唯一标识 */
    private String clientRequestId;

    /** 提问载荷指纹（问题、会话与附件标识摘要） */
    private String payloadHash;

    /** 请求状态：PROCESSING / COMPLETED / FAILED / CANCELLED */
    private String status;

    /** 内部生成尝试编号（显式重试时递增） */
    private Integer attemptNo;

    /** 所属问诊会话 ID（首事务提交后写入） */
    private Long sessionId;

    /** 用户提问消息 ID（首事务提交后写入） */
    private Long userMessageId;

    /** AI 回复消息 ID（成功终态后写入） */
    private Long assistantMessageId;

    /** 处理租约到期时间 */
    private LocalDateTime leaseExpireAt;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;

    /**
     * 创建受理态的请求记录
     *
     * @param userId          患者用户 ID
     * @param clientRequestId 客户端请求标识
     * @param payloadHash     载荷指纹
     * @param attemptNo       尝试编号
     * @param leaseSeconds    租约秒数
     * @param now             当前时间
     * @return 初始化完毕的请求记录
     * @author xiaoqi
     * @date 2026-12-16
     */
    public static ConsultAskRequest processing(
            Long userId,
            String clientRequestId,
            String payloadHash,
            int attemptNo,
            int leaseSeconds,
            LocalDateTime now
    ) {
        return ConsultAskRequest.builder()
                .userId(userId)
                .clientRequestId(clientRequestId)
                .payloadHash(payloadHash)
                .status("PROCESSING")
                .attemptNo(attemptNo)
                .leaseExpireAt(now.plusSeconds(leaseSeconds))
                .createdAt(now)
                .updatedAt(now)
                .build();
    }
}
