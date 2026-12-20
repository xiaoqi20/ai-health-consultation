package com.aihealth.module.consult.service;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.consult.entity.ConsultAskRequest;
import com.aihealth.module.consult.entity.ConsultMessage;
import com.aihealth.module.consult.entity.ConsultSession;
import com.aihealth.module.consult.enums.ConsultAskStatus;
import com.aihealth.module.consult.mapper.ConsultAskRequestMapper;
import com.aihealth.module.consult.mapper.ConsultMessageMapper;
import com.aihealth.module.consult.mapper.ConsultSessionMapper;
import com.aihealth.module.consult.vo.ConsultReplyVO;
import com.aihealth.module.consult.vo.ConsultSummaryCardVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * AI 文本问诊幂等请求服务：认领、重试、完成、取消、结果回放与超时回收
 *
 * @author xiaoqi
 * @date 2026-12-16
 */
@Slf4j
@Service
public class ConsultAskRequestService {

    /** 处理租约秒数（覆盖排队与生成，超时后由扫描任务标记失败） */
    public static final int LEASE_SECONDS = 210;

    private final ConsultAskRequestMapper askRequestMapper;
    private final ConsultSessionMapper consultSessionMapper;
    private final ConsultMessageMapper consultMessageMapper;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;

    public ConsultAskRequestService(
            ConsultAskRequestMapper askRequestMapper,
            ConsultSessionMapper consultSessionMapper,
            ConsultMessageMapper consultMessageMapper,
            TransactionTemplate transactionTemplate,
            ObjectMapper objectMapper
    ) {
        this.askRequestMapper = askRequestMapper;
        this.consultSessionMapper = consultSessionMapper;
        this.consultMessageMapper = consultMessageMapper;
        this.transactionTemplate = transactionTemplate;
        this.objectMapper = objectMapper;
    }

    /**
     * 按当前用户与请求标识查询请求记录
     *
     * @param userId          当前登录用户 ID
     * @param clientRequestId 客户端请求标识
     * @return 请求记录（不存在时为空）
     * @author xiaoqi
     * @date 2026-12-16
     */
    public Optional<ConsultAskRequest> find(Long userId, String clientRequestId) {
        if (userId == null || clientRequestId == null || clientRequestId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(askRequestMapper.selectOne(
                new LambdaQueryWrapper<ConsultAskRequest>()
                        .eq(ConsultAskRequest::getUserId, userId)
                        .eq(ConsultAskRequest::getClientRequestId, clientRequestId.trim())
                        .last("LIMIT 1")
        ));
    }

    /**
     * 计算提问载荷指纹，用于判断同一标识下问题、会话或附件是否被修改
     *
     * @param sessionId   会话 ID（新会话为空）
     * @param sessionType 客户端传入会话模式
     * @param question    提问正文
     * @param docIds      关联健康资料 ID
     * @param fileIds     关联临时附件 ID
     * @return SHA-256 十六进制摘要
     * @author xiaoqi
     * @date 2026-12-16
     */
    public String payloadHash(
            Long sessionId,
            String sessionType,
            String question,
            List<Long> docIds,
            List<Long> fileIds
    ) {
        String normalized = String.join("\u0001",
                sessionId == null ? "" : sessionId.toString(),
                sessionType == null ? "" : sessionType.trim().toUpperCase(),
                question == null ? "" : question.trim(),
                sortedIds(docIds),
                sortedIds(fileIds)
        );
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(normalized.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "计算请求指纹失败，请稍后重试");
        }
    }

    /**
     * 在首事务内写入受理态请求记录（依赖用户与请求标识唯一约束认领）
     *
     * @param userId          当前登录用户 ID
     * @param clientRequestId 客户端请求标识
     * @param payloadHash     载荷指纹
     * @param attemptNo       尝试编号
     * @return 已写入的请求记录
     * @author xiaoqi
     * @date 2026-12-16
     */
    public ConsultAskRequest insertProcessing(
            Long userId,
            String clientRequestId,
            String payloadHash,
            int attemptNo
    ) {
        ConsultAskRequest record = ConsultAskRequest.processing(
                userId,
                clientRequestId.trim(),
                payloadHash,
                attemptNo,
                LEASE_SECONDS,
                LocalDateTime.now()
        );
        askRequestMapper.insert(record);
        return record;
    }

    /**
     * 首事务内回写会话与用户消息标识
     *
     * @param recordId      请求记录 ID
     * @param sessionId     会话 ID
     * @param userMessageId 用户消息 ID
     * @author xiaoqi
     * @date 2026-12-16
     */
    public void updatePrepared(Long recordId, Long sessionId, Long userMessageId) {
        askRequestMapper.update(null, new LambdaUpdateWrapper<ConsultAskRequest>()
                .eq(ConsultAskRequest::getId, recordId)
                .set(ConsultAskRequest::getSessionId, sessionId)
                .set(ConsultAskRequest::getUserMessageId, userMessageId)
                .set(ConsultAskRequest::getUpdatedAt, LocalDateTime.now()));
    }

    /**
     * 对已失败或已取消的请求执行显式重试，原子递增尝试编号
     *
     * @param record 原请求记录
     * @return true 表示重试受理成功，false 表示状态已被其他请求改变
     * @author xiaoqi
     * @date 2026-12-16
     */
    public boolean claimRetry(ConsultAskRequest record) {
        int updated = askRequestMapper.update(null, new LambdaUpdateWrapper<ConsultAskRequest>()
                .eq(ConsultAskRequest::getId, record.getId())
                .eq(ConsultAskRequest::getUserId, record.getUserId())
                .eq(ConsultAskRequest::getAttemptNo, record.getAttemptNo())
                .in(ConsultAskRequest::getStatus,
                        ConsultAskStatus.FAILED.name(), ConsultAskStatus.CANCELLED.name())
                .set(ConsultAskRequest::getStatus, ConsultAskStatus.PROCESSING.name())
                .setSql("attempt_no = attempt_no + 1")
                .set(ConsultAskRequest::getLeaseExpireAt, LocalDateTime.now().plusSeconds(LEASE_SECONDS))
                .set(ConsultAskRequest::getUpdatedAt, LocalDateTime.now()));
        return updated > 0;
    }

    /**
     * 检查请求是否已被取消或状态已变化（跨实例取消依赖数据库状态感知）
     *
     * @param recordId  请求记录 ID
     * @param attemptNo 当前尝试编号
     * @return true 表示当前尝试已不再处于处理态
     * @author xiaoqi
     * @date 2026-12-16
     */
    public boolean isAttemptStopped(Long recordId, int attemptNo) {
        ConsultAskRequest current = askRequestMapper.selectById(recordId);
        if (current == null) {
            return true;
        }
        return current.getAttemptNo() == null
                || current.getAttemptNo() != attemptNo
                || !ConsultAskStatus.PROCESSING.matches(current.getStatus());
    }

    /**
     * 将仍属于当前尝试的处理中请求标记为失败
     *
     * @param recordId  请求记录 ID
     * @param attemptNo 当前尝试编号
     * @author xiaoqi
     * @date 2026-12-16
     */
    public void markFailed(Long recordId, int attemptNo) {
        askRequestMapper.update(null, new LambdaUpdateWrapper<ConsultAskRequest>()
                .eq(ConsultAskRequest::getId, recordId)
                .eq(ConsultAskRequest::getAttemptNo, attemptNo)
                .eq(ConsultAskRequest::getStatus, ConsultAskStatus.PROCESSING.name())
                .set(ConsultAskRequest::getStatus, ConsultAskStatus.FAILED.name())
                .set(ConsultAskRequest::getUpdatedAt, LocalDateTime.now()));
    }

    /**
     * 取消指定请求：已完成保持完成，处理中改为已取消，重复取消安全
     *
     * @param userId          当前登录用户 ID
     * @param clientRequestId 客户端请求标识
     * @return 取消后的最新请求记录
     * @author xiaoqi
     * @date 2026-12-16
     */
    public ConsultAskRequest cancel(Long userId, String clientRequestId) {
        ConsultAskRequest record = find(userId, clientRequestId)
                .orElseThrow(() -> new BusinessException(ErrorCode.BAD_REQUEST, "提问请求不存在或已过期"));
        if (!ConsultAskStatus.PROCESSING.matches(record.getStatus())) {
            return record;
        }
        askRequestMapper.update(null, new LambdaUpdateWrapper<ConsultAskRequest>()
                .eq(ConsultAskRequest::getId, record.getId())
                .eq(ConsultAskRequest::getUserId, userId)
                .eq(ConsultAskRequest::getStatus, ConsultAskStatus.PROCESSING.name())
                .set(ConsultAskRequest::getStatus, ConsultAskStatus.CANCELLED.name())
                .set(ConsultAskRequest::getUpdatedAt, LocalDateTime.now()));
        return askRequestMapper.selectById(record.getId());
    }

    /**
     * 完成态事务：仅当请求仍属于当前尝试且处理中时保存回复并更新会话摘要
     *
     * @param userId    当前登录用户 ID
     * @param recordId  请求记录 ID
     * @param attemptNo 当前尝试编号
     * @param aiMessage 待保存的 AI 回复消息
     * @param replyTime 回复生成时间
     * @return 已保存的消息（状态不匹配时为 null）
     * @author xiaoqi
     * @date 2026-12-16
     */
    public ConsultMessage saveCompleted(
            Long userId,
            Long recordId,
            int attemptNo,
            ConsultMessage aiMessage,
            LocalDateTime replyTime
    ) {
        return transactionTemplate.execute(status -> {
            int updated = askRequestMapper.update(null, new LambdaUpdateWrapper<ConsultAskRequest>()
                    .eq(ConsultAskRequest::getId, recordId)
                    .eq(ConsultAskRequest::getUserId, userId)
                    .eq(ConsultAskRequest::getAttemptNo, attemptNo)
                    .eq(ConsultAskRequest::getStatus, ConsultAskStatus.PROCESSING.name())
                    .set(ConsultAskRequest::getStatus, ConsultAskStatus.COMPLETED.name())
                    .set(ConsultAskRequest::getUpdatedAt, replyTime));
            if (updated == 0) {
                return null;
            }
            consultMessageMapper.insert(aiMessage);
            askRequestMapper.update(null, new LambdaUpdateWrapper<ConsultAskRequest>()
                    .eq(ConsultAskRequest::getId, recordId)
                    .set(ConsultAskRequest::getAssistantMessageId, aiMessage.getId())
                    .set(ConsultAskRequest::getUpdatedAt, replyTime));
            consultSessionMapper.update(null, new LambdaUpdateWrapper<ConsultSession>()
                    .eq(ConsultSession::getId, aiMessage.getSessionId())
                    .eq(ConsultSession::getUserId, userId)
                    .setSql("message_count = message_count + 1")
                    .set(ConsultSession::getLastMessagePreview, abbreviate(aiMessage.getContent(), 80))
                    .set(ConsultSession::getLastActiveAt, replyTime)
                    .set(ConsultSession::getUpdatedAt, replyTime));
            return aiMessage;
        });
    }

    /**
     * 回放已保存的成功结果，不重复调用模型或计数
     *
     * @param userId 当前登录用户 ID
     * @param record 已完成的请求记录
     * @return 完整回复视图
     * @author xiaoqi
     * @date 2026-12-16
     */
    public ConsultReplyVO replay(Long userId, ConsultAskRequest record) {
        ConsultSession session = consultSessionMapper.selectById(record.getSessionId());
        if (session == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "原问诊会话已被删除，请重新发起提问");
        }
        ConsultMessage aiMessage = consultMessageMapper.selectById(record.getAssistantMessageId());
        if (aiMessage == null || !userId.equals(aiMessage.getUserId())) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "原回复记录不可用，请重新发起提问");
        }
        return ConsultReplyVO.builder()
                .sessionId(session.getId())
                .userMessageId(record.getUserMessageId())
                .messageId(aiMessage.getId())
                .sessionTitle(session.getTitle())
                .sessionType(session.getSessionType())
                .replyType(aiMessage.getReplyType())
                .answerText(aiMessage.getContent())
                .summaryCard(deserializeCard(aiMessage.getSummaryCardJson()))
                .urgentNotice(aiMessage.getUrgentNotice() == null ? "" : aiMessage.getUrgentNotice())
                .disclaimer(aiMessage.getDisclaimer())
                .degraded(false)
                .createdAt(DateTimeUtil.formatDateTime(aiMessage.getCreatedAt()))
                .requestId(record.getClientRequestId())
                .quickReplies(List.of())
                .build();
    }

    /**
     * 扫描并回收进程异常退出后遗留的超时处理中请求
     *
     * @author xiaoqi
     * @date 2026-12-16
     */
    @Scheduled(fixedDelay = 60_000L)
    public void expireStaleProcessing() {
        try {
            int expired = askRequestMapper.update(null, new LambdaUpdateWrapper<ConsultAskRequest>()
                    .eq(ConsultAskRequest::getStatus, ConsultAskStatus.PROCESSING.name())
                    .lt(ConsultAskRequest::getLeaseExpireAt, LocalDateTime.now())
                    .set(ConsultAskRequest::getStatus, ConsultAskStatus.FAILED.name())
                    .set(ConsultAskRequest::getUpdatedAt, LocalDateTime.now()));
            if (expired > 0) {
                log.warn("回收超时未完成的问诊请求数量: {}", expired);
            }
        } catch (Exception ex) {
            log.warn("扫描超时问诊请求失败: {}", ex.getMessage());
        }
    }

    private String sortedIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return "";
        }
        return ids.stream()
                .filter(id -> id != null)
                .sorted()
                .map(String::valueOf)
                .reduce((a, b) -> a + "," + b)
                .orElse("");
    }

    private ConsultSummaryCardVO deserializeCard(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, ConsultSummaryCardVO.class);
        } catch (Exception ex) {
            log.warn("回放参考卡片解析失败: {}", ex.getMessage());
            return null;
        }
    }

    private String abbreviate(String text, int maxLen) {
        if (text == null) {
            return "";
        }
        return text.length() <= maxLen ? text : text.substring(0, maxLen) + "...";
    }
}
