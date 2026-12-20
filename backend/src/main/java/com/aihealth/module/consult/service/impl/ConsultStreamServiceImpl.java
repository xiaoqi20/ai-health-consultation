package com.aihealth.module.consult.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.config.AppProperties;
import com.aihealth.module.consult.client.AiConsultGatewayClient;
import com.aihealth.module.consult.client.AiConsultGatewayRequest;
import com.aihealth.module.consult.client.AiConsultGatewayResponse;
import com.aihealth.module.consult.client.ConsultStreamGateway;
import com.aihealth.module.consult.dto.ConsultAskDTO;
import com.aihealth.module.consult.dto.ConsultCancelDTO;
import com.aihealth.module.consult.entity.ConsultAskRequest;
import com.aihealth.module.consult.entity.ConsultMessage;
import com.aihealth.module.consult.entity.ConsultMessageAttachment;
import com.aihealth.module.consult.entity.ConsultSession;
import com.aihealth.module.consult.enums.ConsultAskStatus;
import com.aihealth.module.consult.enums.ConsultSessionType;
import com.aihealth.module.consult.mapper.ConsultMessageAttachmentMapper;
import com.aihealth.module.consult.mapper.ConsultMessageMapper;
import com.aihealth.module.consult.mapper.ConsultSessionMapper;
import com.aihealth.module.consult.service.ConsultAskRequestService;
import com.aihealth.module.consult.service.ConsultGatewayContextAssembler;
import com.aihealth.module.consult.service.ConsultGatewayContextAssembler.Preflight;
import com.aihealth.module.consult.service.ConsultReplyAssembler;
import com.aihealth.module.consult.service.ConsultReplyAssembler.AssembledReply;
import com.aihealth.module.consult.service.ConsultStreamService;
import com.aihealth.module.consult.service.ConsultStreamSink;
import com.aihealth.module.consult.service.ConsultTextRateLimiter;
import com.aihealth.module.consult.vo.ConsultCancelVO;
import com.aihealth.module.consult.vo.ConsultReplyVO;
import com.aihealth.module.consult.vo.ConsultSummaryCardVO;
import com.aihealth.module.library.service.HealthLibraryService;
import com.aihealth.module.library.vo.HealthDocVO;
import com.aihealth.module.library.vo.HealthFileVO;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import java.io.BufferedReader;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 患者端 AI 文本问诊流式实现：幂等认领、首末短事务、事务外代理、停止与超时回收
 *
 * @author xiaoqi
 * @date 2026-12-16
 */
@Slf4j
@Service
public class ConsultStreamServiceImpl implements ConsultStreamService, DisposableBean {

    /** 单次流式问诊总时长预算（秒） */
    private static final long TOTAL_BUDGET_SECONDS = 180L;

    /** 上游正文空闲超时（秒） */
    private static final long IDLE_TIMEOUT_SECONDS = 60L;

    /** 心跳间隔（秒） */
    private static final long HEARTBEAT_SECONDS = 10L;

    /** 跨实例取消状态检查间隔（毫秒） */
    private static final long DB_CHECK_INTERVAL_MS = 5_000L;

    /** 单帧最大字符数 */
    private static final int MAX_FRAME_CHARS = 64 * 1024;

    /** 单个正文增量最大字符数 */
    private static final int MAX_DELTA_CHARS = 8 * 1024;

    /** 单实例最大并发与排队总数（16 路生成 + 8 路排队） */
    private static final int MAX_CONCURRENT_REQUESTS = 24;

    /** 允许的阶段编码白名单 */
    private static final Set<String> ALLOWED_STAGES = Set.of(
            "understanding", "reading_docs", "retrieving", "generating"
    );

    /** 单次提问最多允许关联的资料与附件总数 */
    private static final int MAX_TOTAL_ATTACHMENTS = 5;

    private final ConsultAskRequestService askRequestService;
    private final ConsultTextRateLimiter rateLimiter;
    private final ConsultGatewayContextAssembler contextAssembler;
    private final ConsultStreamGateway streamGateway;
    private final AiConsultGatewayClient aiConsultGatewayClient;
    private final ConsultSessionMapper consultSessionMapper;
    private final ConsultMessageMapper consultMessageMapper;
    private final ConsultMessageAttachmentMapper attachmentMapper;
    private final HealthLibraryService healthLibraryService;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;
    private final AppProperties appProperties;
    private final Executor executor;

    private final ScheduledExecutorService scheduler;
    private final AtomicInteger concurrentInUse = new AtomicInteger(0);
    private final Map<String, Execution> executions = new ConcurrentHashMap<>();

    public ConsultStreamServiceImpl(
            ConsultAskRequestService askRequestService,
            ConsultTextRateLimiter rateLimiter,
            ConsultGatewayContextAssembler contextAssembler,
            ConsultStreamGateway streamGateway,
            AiConsultGatewayClient aiConsultGatewayClient,
            ConsultSessionMapper consultSessionMapper,
            ConsultMessageMapper consultMessageMapper,
            ConsultMessageAttachmentMapper attachmentMapper,
            HealthLibraryService healthLibraryService,
            TransactionTemplate transactionTemplate,
            ObjectMapper objectMapper,
            AppProperties appProperties,
            @Qualifier("consultStreamExecutor") Executor executor
    ) {
        this.askRequestService = askRequestService;
        this.rateLimiter = rateLimiter;
        this.contextAssembler = contextAssembler;
        this.streamGateway = streamGateway;
        this.aiConsultGatewayClient = aiConsultGatewayClient;
        this.consultSessionMapper = consultSessionMapper;
        this.consultMessageMapper = consultMessageMapper;
        this.attachmentMapper = attachmentMapper;
        this.healthLibraryService = healthLibraryService;
        this.transactionTemplate = transactionTemplate;
        this.objectMapper = objectMapper;
        this.appProperties = appProperties;
        this.executor = executor;
        this.scheduler = Executors.newScheduledThreadPool(2, runnable -> {
            Thread thread = new Thread(runnable, "consult-stream-watchdog");
            thread.setDaemon(true);
            return thread;
        });
    }

    @Override
    public void startStream(Long currentUserId, ConsultAskDTO dto, ConsultStreamSink sink) {
        String requestId = dto.clientRequestId() == null ? "" : dto.clientRequestId().trim();
        if (requestId.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "缺少请求标识");
        }
        String question = dto.question() == null ? "" : dto.question().trim();
        if (question.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请先输入您的健康问题");
        }
        List<Long> docIds = dto.attachedDocIds() == null ? List.of() : dto.attachedDocIds();
        List<Long> fileIds = dto.attachedFileIds() == null ? List.of() : dto.attachedFileIds();
        if (docIds.size() + fileIds.size() > MAX_TOTAL_ATTACHMENTS) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "单次提问最多关联 5 份健康资料或附件");
        }
        String payloadHash = askRequestService.payloadHash(
                dto.sessionId(), dto.sessionType(), question, docIds, fileIds);
        boolean retry = Boolean.TRUE.equals(dto.retry());

        // 1、先按请求标识判断已有状态：已完成直接回放，处理中或未显式重试直接拒绝
        ConsultAskRequest retryRecord = null;
        Optional<ConsultAskRequest> existingOpt = askRequestService.find(currentUserId, requestId);
        if (existingOpt.isPresent()) {
            ConsultAskRequest existing = existingOpt.get();
            if (!Objects.equals(existing.getPayloadHash(), payloadHash)) {
                throw new BusinessException(ErrorCode.CONFLICT);
            }
            if (ConsultAskStatus.COMPLETED.matches(existing.getStatus())) {
                replayStream(currentUserId, existing, sink);
                return;
            }
            if (ConsultAskStatus.PROCESSING.matches(existing.getStatus())) {
                throw new BusinessException(ErrorCode.REQUEST_PROCESSING);
            }
            if (!retry) {
                throw new BusinessException(ConsultAskStatus.FAILED.matches(existing.getStatus())
                        ? ErrorCode.REQUEST_FAILED
                        : ErrorCode.REQUEST_CANCELLED);
            }
            if (!askRequestService.claimRetry(existing)) {
                throw new BusinessException(ErrorCode.REQUEST_PROCESSING);
            }
            retryRecord = askRequestService.find(currentUserId, requestId)
                    .orElseThrow(() -> new BusinessException(ErrorCode.REQUEST_PROCESSING));
        }

        // 2、建流前校验资料附件归属与档案授权，并取得配额、用户槽位与全局容量
        Preflight preflight;
        try {
            preflight = contextAssembler.preflight(currentUserId, dto.sessionType(), docIds, fileIds);
            rateLimiter.checkAndConsumeMinuteQuota(currentUserId);
        } catch (RuntimeException ex) {
            failRetryIfNeeded(retryRecord);
            throw ex;
        }
        String slotId = requestId + ":" + (retryRecord == null ? 1 : retryRecord.getAttemptNo());
        if (!rateLimiter.tryAcquireStreamSlot(currentUserId, slotId)) {
            failRetryIfNeeded(retryRecord);
            throw new BusinessException(ErrorCode.BAD_REQUEST, "您有正在生成的回答，请等待完成或先停止");
        }
        if (!tryAcquireCapacity()) {
            rateLimiter.releaseStreamSlot(currentUserId, slotId);
            failRetryIfNeeded(retryRecord);
            throw new BusinessException(ErrorCode.BAD_REQUEST, "当前咨询人数较多，请稍后重试");
        }

        boolean handedOff = false;
        Execution execution = null;
        try {
            Execution created = retryRecord != null
                    ? prepareRetry(currentUserId, requestId, question, docIds, fileIds, retryRecord, preflight, sink, slotId)
                    : prepareNew(currentUserId, requestId, payloadHash, question, docIds, fileIds, dto, preflight, sink, slotId);
            execution = created;
            executions.put(key(currentUserId, requestId), created);
            sink.onAbort(() -> handleDownstreamAbort(created));
            sink.event("meta", metaPayload(created));
            startHeartbeat(created);
            try {
                executor.execute(() -> runExecution(created));
            } catch (RuntimeException ex) {
                // 队列已满或线程池关闭：建流后统一以 SSE 错误事件收尾，不混入普通 JSON 包装
                failAndSendError(created, "AI_UPSTREAM_ERROR", "当前咨询人数较多，请稍后重试", true);
                cleanup(created);
                handedOff = true;
                return;
            }
            handedOff = true;
        } catch (DuplicateKeyException ex) {
            ConsultAskRequest concurrent = askRequestService.find(currentUserId, requestId).orElse(null);
            if (concurrent != null && ConsultAskStatus.COMPLETED.matches(concurrent.getStatus())) {
                replayStream(currentUserId, concurrent, sink);
                return;
            }
            throw new BusinessException(ErrorCode.REQUEST_PROCESSING);
        } catch (RuntimeException ex) {
            if (execution != null) {
                cleanup(execution);
            }
            failRetryIfNeeded(retryRecord);
            throw ex;
        } finally {
            if (!handedOff && execution == null) {
                rateLimiter.releaseStreamSlot(currentUserId, slotId);
                releaseCapacity();
            }
        }
    }

    @Override
    public ConsultCancelVO cancel(Long currentUserId, ConsultCancelDTO dto) {
        ConsultAskRequest record = askRequestService.cancel(currentUserId, dto.clientRequestId());
        Execution execution = executions.get(key(currentUserId, dto.clientRequestId()));
        if (execution != null) {
            execution.cancelRequested.set(true);
            closeUpstream(execution);
        }
        return new ConsultCancelVO(record.getClientRequestId(), record.getStatus());
    }

    /**
     * 首事务：认领请求并保存会话、用户消息与附件快照（唯一约束冲突时整体回滚）
     */
    private Execution prepareNew(
            Long userId,
            String requestId,
            String payloadHash,
            String question,
            List<Long> docIds,
            List<Long> fileIds,
            ConsultAskDTO dto,
            Preflight preflight,
            ConsultStreamSink sink,
            String slotId
    ) {
        PreparedContext prepared = transactionTemplate.execute(status -> {
            ConsultAskRequest record = askRequestService.insertProcessing(userId, requestId, payloadHash, 1);
            LocalDateTime now = LocalDateTime.now();
            ConsultSession session;
            if (dto.sessionId() == null) {
                session = ConsultSession.create(
                        userId, buildSessionTitle(question), preflight.sessionType().name(), now);
                consultSessionMapper.insert(session);
            } else {
                session = requireOwnedSession(userId, dto.sessionId());
            }
            ConsultMessage userMessage = ConsultMessage.ofUser(session.getId(), userId, question, now);
            consultMessageMapper.insert(userMessage);
            saveAttachments(userId, userMessage.getId(), preflight.ownedDocs(), preflight.ownedFiles(), now);
            if (!preflight.ownedFiles().isEmpty()) {
                List<Long> boundFileIds = preflight.ownedFiles().stream().map(HealthFileVO::fileId).toList();
                healthLibraryService.markConsultFilesBound(userId, boundFileIds, userMessage.getId());
            }
            consultSessionMapper.update(null, new LambdaUpdateWrapper<ConsultSession>()
                    .eq(ConsultSession::getId, session.getId())
                    .eq(ConsultSession::getUserId, userId)
                    .setSql("message_count = message_count + 1")
                    .set(ConsultSession::getLastActiveAt, now)
                    .set(ConsultSession::getUpdatedAt, now));
            List<AiConsultGatewayRequest.HistoryItem> history =
                    contextAssembler.loadHistoryBefore(session.getId(), userId, userMessage.getId());
            askRequestService.updatePrepared(record.getId(), session.getId(), userMessage.getId());
            record.setSessionId(session.getId());
            record.setUserMessageId(userMessage.getId());
            return new PreparedContext(record, session, userMessage, history);
        });
        if (prepared == null) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "保存提问记录失败，请稍后重试");
        }
        AiConsultGatewayRequest gatewayRequest = contextAssembler.buildRequest(
                userId, preflight, question, prepared.history(), docIds, fileIds);
        return new Execution(
                userId, requestId, prepared.record(), prepared.session(), prepared.userMessage(),
                gatewayRequest, sink, slotId, 1);
    }

    /**
     * 显式重试：复用原会话与用户消息，不重复落库、绑定附件或计数
     */
    private Execution prepareRetry(
            Long userId,
            String requestId,
            String question,
            List<Long> docIds,
            List<Long> fileIds,
            ConsultAskRequest record,
            Preflight preflight,
            ConsultStreamSink sink,
            String slotId
    ) {
        ConsultSession session = requireOwnedSession(userId, record.getSessionId());
        ConsultMessage userMessage = consultMessageMapper.selectById(record.getUserMessageId());
        if (userMessage == null || !userId.equals(userMessage.getUserId())) {
            askRequestService.markFailed(record.getId(), record.getAttemptNo());
            throw new BusinessException(ErrorCode.BAD_REQUEST, "原提问记录不可用，请重新发起提问");
        }
        Preflight effective = new Preflight(
                preflight.ownedDocs(),
                preflight.ownedFiles(),
                com.aihealth.module.consult.enums.ConsultSessionType.resolveOrDefault(session.getSessionType()),
                preflight.profileSummary()
        );
        List<AiConsultGatewayRequest.HistoryItem> history =
                contextAssembler.loadHistoryBefore(session.getId(), userId, userMessage.getId());
        AiConsultGatewayRequest gatewayRequest = contextAssembler.buildRequest(
                userId, effective, question, history, docIds, fileIds);
        return new Execution(
                userId, requestId, record, session, userMessage, gatewayRequest, sink, slotId,
                record.getAttemptNo() == null ? 1 : record.getAttemptNo());
    }

    /**
     * 已完成请求回放：仅发送 meta + done，不消耗配额、不重复调用模型
     */
    private void replayStream(Long userId, ConsultAskRequest record, ConsultStreamSink sink) {
        ConsultReplyVO reply = askRequestService.replay(userId, record);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("requestId", record.getClientRequestId());
        meta.put("sessionId", reply.sessionId());
        meta.put("userMessageId", reply.userMessageId());
        meta.put("sessionTitle", reply.sessionTitle());
        meta.put("sessionType", reply.sessionType());
        sink.event("meta", meta);
        sink.event("done", reply);
        sink.complete();
    }

    /**
     * 事务外代理执行：离线模式直出结果，在线模式消费上游 SSE 并在终态落库
     */
    private void runExecution(Execution execution) {
        long startNs = System.nanoTime();
        try {
            if (execution.cancelRequested.get()) {
                finishQuietly(execution);
                return;
            }
            if (isMockProvider()) {
                execution.sink.event("stage", stagePayload("generating", "正在整理回答…"));
                AiConsultGatewayResponse response = aiConsultGatewayClient.consult(execution.gatewayRequest);
                handleResult(execution, response, elapsedMs(startNs));
                return;
            }
            try (ConsultStreamGateway.UpstreamStream upstream = streamGateway.open(execution.gatewayRequest)) {
                execution.upstream = upstream;
                if (upstream.statusCode() != 200
                        || upstream.contentType() == null
                        || !upstream.contentType().toLowerCase().contains("text/event-stream")) {
                    fallbackBeforeBody(execution, startNs);
                    return;
                }
                consumeFrames(execution, upstream.reader(), startNs);
            }
        } catch (Exception ex) {
            if (execution.cancelRequested.get()) {
                finishQuietly(execution);
            } else if (!execution.deltaSent.get()) {
                log.warn("流式问诊上游不可用，切换安全降级: requestId={}, reason={}",
                        execution.requestId, ex.getClass().getSimpleName());
                fallbackBeforeBody(execution, startNs);
            } else {
                failAndSendError(execution, "AI_UPSTREAM_ERROR", "回答生成中断，请稍后重试", true);
            }
        } finally {
            cleanup(execution);
        }
    }

    private void consumeFrames(Execution execution, BufferedReader reader, long startNs) throws IOException {
        String eventName = null;
        StringBuilder data = null;
        int frameChars = 0;
        String line;
        while ((line = reader.readLine()) != null) {
            if (execution.cancelRequested.get() || execution.terminal.get()) {
                return;
            }
            execution.lastFrameAt = System.currentTimeMillis();
            if (line.isEmpty()) {
                if (eventName != null) {
                    dispatchFrame(execution, eventName, data == null ? "" : data.toString(), startNs);
                }
                eventName = null;
                data = null;
                frameChars = 0;
                continue;
            }
            if (line.startsWith(":")) {
                continue;
            }
            frameChars += line.length();
            if (frameChars > MAX_FRAME_CHARS) {
                failAndSendError(execution, "AI_UPSTREAM_ERROR", "回答数据异常，请稍后重试", true);
                return;
            }
            if (line.startsWith("event:")) {
                eventName = line.substring(6).trim();
            } else if (line.startsWith("data:")) {
                String chunk = line.substring(5);
                if (chunk.startsWith(" ")) {
                    chunk = chunk.substring(1);
                }
                if (data == null) {
                    data = new StringBuilder();
                } else {
                    data.append('\n');
                }
                data.append(chunk);
            }
        }
        if (!execution.terminal.get() && !execution.cancelRequested.get()) {
            failAndSendError(execution, "AI_UPSTREAM_ERROR", "回答生成中断，请稍后重试", true);
        }
    }

    private void dispatchFrame(Execution execution, String eventName, String json, long startNs) {
        JsonNode node;
        try {
            node = objectMapper.readTree(json);
        } catch (Exception ex) {
            failAndSendError(execution, "AI_UPSTREAM_ERROR", "回答数据异常，请稍后重试", true);
            return;
        }
        switch (eventName) {
            case "stage" -> {
                String stage = node.path("stage").asString("");
                String label = node.path("label").asString("");
                if (ALLOWED_STAGES.contains(stage) && !label.isBlank()) {
                    execution.sink.event("stage", stagePayload(stage, label));
                }
            }
            case "delta" -> {
                String content = node.path("content").asString("");
                if (content.isBlank() || content.length() > MAX_DELTA_CHARS) {
                    return;
                }
                execution.deltaSent.set(true);
                execution.sink.event("delta", Map.of("content", content));
            }
            case "result" -> {
                AiConsultGatewayResponse response;
                try {
                    response = objectMapper.readValue(json, AiConsultGatewayResponse.class);
                } catch (Exception ex) {
                    failAndSendError(execution, "RESULT_INCOMPLETE", "回答校验未通过，请稍后重试", true);
                    return;
                }
                handleResult(execution, response, elapsedMs(startNs));
            }
            case "error" -> {
                String code = node.path("code").asString("AI_UPSTREAM_ERROR");
                String message = node.path("message").asString("回答生成中断，请稍后重试");
                boolean retryable = node.path("retryable").asBoolean(true);
                failAndSendError(execution, code, message, retryable);
            }
            default -> {
                // 非白名单事件直接忽略，避免透传内部状态
            }
        }
    }

    /**
     * 结果落库（短事务 2）后发送 done；状态不匹配时回放已完成结果或静默结束
     */
    private void handleResult(Execution execution, AiConsultGatewayResponse response, int latencyMs) {
        if (execution.terminal.get() || execution.cancelRequested.get()) {
            return;
        }
        AssembledReply assembled = ConsultReplyAssembler.assemble(response);
        if (assembled.answerText().isBlank()) {
            failAndSendError(execution, "RESULT_INCOMPLETE", "回答校验未通过，请稍后重试", true);
            return;
        }
        LocalDateTime replyTime = LocalDateTime.now();
        ConsultMessage aiMessage = ConsultMessage.ofAssistant(
                execution.session.getId(),
                execution.userId,
                assembled.answerText(),
                assembled.replyType(),
                serializeCard(assembled.summaryCard()),
                assembled.urgentNotice(),
                assembled.disclaimer(),
                response.provider(),
                latencyMs,
                replyTime
        );
        ConsultMessage saved;
        try {
            saved = askRequestService.saveCompleted(
                    execution.userId, execution.record.getId(), execution.attemptNo, aiMessage, replyTime);
        } catch (Exception ex) {
            log.warn("保存流式问诊回复失败: requestId={}, reason={}",
                    execution.requestId, ex.getClass().getSimpleName());
            failAndSendError(execution, "RESULT_INCOMPLETE", "回答保存失败，请稍后重试", true);
            return;
        }
        if (saved == null) {
            ConsultAskRequest current = askRequestService
                    .find(execution.userId, execution.requestId)
                    .orElse(null);
            if (current != null && ConsultAskStatus.COMPLETED.matches(current.getStatus())) {
                replyCompleted(execution, askRequestService.replay(execution.userId, current));
            } else {
                finishQuietly(execution);
            }
            return;
        }
        if (!execution.terminal.compareAndSet(false, true)) {
            return;
        }
        execution.sink.event("done", buildReplyVO(execution, saved, assembled, response.degraded(), replyTime));
        execution.sink.complete();
    }

    private void replyCompleted(Execution execution, ConsultReplyVO reply) {
        if (!execution.terminal.compareAndSet(false, true)) {
            return;
        }
        execution.sink.event("done", reply);
        execution.sink.complete();
    }

    /**
     * 正文发出前上游不可用：返回明确标记降级的文本结果，不伪造增量正文
     */
    private void fallbackBeforeBody(Execution execution, long startNs) {
        if (execution.terminal.get() || execution.cancelRequested.get()) {
            finishQuietly(execution);
            return;
        }
        AiConsultGatewayResponse response = aiConsultGatewayClient.fallback(execution.gatewayRequest);
        handleResult(execution, response, elapsedMs(startNs));
    }

    private void failAndSendError(Execution execution, String code, String message, boolean retryable) {
        if (!execution.terminal.compareAndSet(false, true)) {
            return;
        }
        askRequestService.markFailed(execution.record.getId(), execution.attemptNo);
        execution.sink.event("error", errorPayload(execution.requestId, code, message, retryable));
        execution.sink.complete();
        closeUpstream(execution);
    }

    private void finishQuietly(Execution execution) {
        execution.terminal.set(true);
        execution.sink.complete();
        closeUpstream(execution);
    }

    private void handleDownstreamAbort(Execution execution) {
        execution.cancelRequested.set(true);
        closeUpstream(execution);
        try {
            askRequestService.cancel(execution.userId, execution.requestId);
        } catch (Exception ex) {
            log.debug("下游断开后确认请求状态失败: requestId={}", execution.requestId);
        }
    }

    private void startHeartbeat(Execution execution) {
        execution.heartbeat = scheduler.scheduleAtFixedRate(() -> {
            try {
                execution.sink.comment("ping");
                long now = System.currentTimeMillis();
                if (now - execution.startedAt > TOTAL_BUDGET_SECONDS * 1000L) {
                    failAndSendError(execution, "AI_TIMEOUT", "回答生成超时，请稍后重试", true);
                    return;
                }
                if (now - execution.lastFrameAt > IDLE_TIMEOUT_SECONDS * 1000L) {
                    failAndSendError(execution, "AI_TIMEOUT", "回答生成超时，请稍后重试", true);
                    return;
                }
                if (execution.cancelRequested.get()) {
                    closeUpstream(execution);
                    return;
                }
                if (now - execution.lastDbCheckAt > DB_CHECK_INTERVAL_MS) {
                    execution.lastDbCheckAt = now;
                    if (askRequestService.isAttemptStopped(execution.record.getId(), execution.attemptNo)) {
                        execution.cancelRequested.set(true);
                        closeUpstream(execution);
                    }
                }
            } catch (Exception ignored) {
                // 心跳异常不中断业务，等待任务自身清理
            }
        }, HEARTBEAT_SECONDS, HEARTBEAT_SECONDS, TimeUnit.SECONDS);
    }

    private void cleanup(Execution execution) {
        ScheduledFuture<?> heartbeat = execution.heartbeat;
        if (heartbeat != null) {
            heartbeat.cancel(false);
        }
        closeUpstream(execution);
        executions.remove(key(execution.userId, execution.requestId), execution);
        rateLimiter.releaseStreamSlot(execution.userId, execution.slotId);
        releaseCapacity();
    }

    private void closeUpstream(Execution execution) {
        ConsultStreamGateway.UpstreamStream upstream = execution.upstream;
        if (upstream != null) {
            try {
                upstream.close();
            } catch (Exception ignored) {
                // 关闭上游时忽略异常
            }
        }
    }

    private boolean tryAcquireCapacity() {
        while (true) {
            int current = concurrentInUse.get();
            if (current >= MAX_CONCURRENT_REQUESTS) {
                return false;
            }
            if (concurrentInUse.compareAndSet(current, current + 1)) {
                return true;
            }
        }
    }

    private void releaseCapacity() {
        concurrentInUse.updateAndGet(value -> value > 0 ? value - 1 : 0);
    }

    private void failRetryIfNeeded(ConsultAskRequest retryRecord) {
        if (retryRecord != null) {
            askRequestService.markFailed(retryRecord.getId(), retryRecord.getAttemptNo());
        }
    }

    private ConsultSession requireOwnedSession(Long userId, Long sessionId) {
        ConsultSession session = consultSessionMapper.selectById(sessionId);
        if (session == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "问诊会话不存在或已被删除");
        }
        if (!Objects.equals(session.getUserId(), userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问他人的问诊会话");
        }
        return session;
    }

    private void saveAttachments(
            Long userId,
            Long messageId,
            List<HealthDocVO> docs,
            List<HealthFileVO> files,
            LocalDateTime now
    ) {
        for (HealthDocVO doc : docs) {
            attachmentMapper.insert(ConsultMessageAttachment.ofLibraryDoc(
                    messageId, userId, doc.id(), abbreviate(doc.title(), 128), now));
        }
        for (HealthFileVO file : files) {
            attachmentMapper.insert(ConsultMessageAttachment.ofUploadFile(
                    messageId, userId, file.fileId(), abbreviate(file.fileName(), 128), now));
        }
    }

    private String serializeCard(ConsultSummaryCardVO card) {
        if (card == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(card);
        } catch (Exception ex) {
            log.warn("序列化参考卡片失败: {}", ex.getMessage());
            return null;
        }
    }

    private Map<String, Object> metaPayload(Execution execution) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("requestId", execution.requestId);
        meta.put("sessionId", execution.session.getId());
        meta.put("userMessageId", execution.userMessage.getId());
        meta.put("sessionTitle", execution.session.getTitle());
        meta.put("sessionType", execution.session.getSessionType());
        return meta;
    }

    private Map<String, Object> stagePayload(String stage, String label) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("stage", stage);
        payload.put("label", label);
        return payload;
    }

    private Map<String, Object> errorPayload(String requestId, String code, String message, boolean retryable) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("requestId", requestId);
        payload.put("code", code);
        payload.put("message", message);
        payload.put("retryable", retryable);
        return payload;
    }

    private ConsultReplyVO buildReplyVO(
            Execution execution,
            ConsultMessage saved,
            AssembledReply assembled,
            boolean degraded,
            LocalDateTime replyTime
    ) {
        return ConsultReplyVO.builder()
                .sessionId(execution.session.getId())
                .userMessageId(execution.userMessage.getId())
                .messageId(saved.getId())
                .sessionTitle(execution.session.getTitle())
                .sessionType(execution.session.getSessionType())
                .replyType(assembled.replyType())
                .answerText(assembled.answerText())
                .summaryCard(assembled.summaryCard())
                .urgentNotice(assembled.urgentNotice())
                .disclaimer(assembled.disclaimer())
                .degraded(degraded)
                .createdAt(DateTimeUtil.formatDateTime(replyTime))
                .requestId(execution.requestId)
                .quickReplies(assembled.quickReplies())
                .build();
    }

    private boolean isMockProvider() {
        String provider = appProperties.getAi().getProvider();
        return provider == null || provider.isBlank() || "mock".equalsIgnoreCase(provider.trim());
    }

    private int elapsedMs(long startNs) {
        return (int) Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
    }

    private String buildSessionTitle(String question) {
        return abbreviate(question.replaceAll("\\s+", " "), 24);
    }

    private String abbreviate(String text, int maxLen) {
        if (text == null) {
            return "";
        }
        return text.length() <= maxLen ? text : text.substring(0, maxLen) + "...";
    }

    private String key(Long userId, String requestId) {
        return userId + ":" + requestId;
    }

    @Override
    public void destroy() {
        scheduler.shutdownNow();
        executions.values().forEach(this::closeUpstream);
        executions.clear();
    }

    /** 首事务输出的会话、消息与历史上下文 */
    private record PreparedContext(
            ConsultAskRequest record,
            ConsultSession session,
            ConsultMessage userMessage,
            List<AiConsultGatewayRequest.HistoryItem> history
    ) {
    }

    /** 单次流式执行上下文 */
    private static final class Execution {

        private final Long userId;
        private final String requestId;
        private final ConsultAskRequest record;
        private final ConsultSession session;
        private final ConsultMessage userMessage;
        private final AiConsultGatewayRequest gatewayRequest;
        private final ConsultStreamSink sink;
        private final String slotId;
        private final int attemptNo;
        private final long startedAt = System.currentTimeMillis();
        private final AtomicBoolean cancelRequested = new AtomicBoolean(false);
        private final AtomicBoolean terminal = new AtomicBoolean(false);
        private final AtomicBoolean deltaSent = new AtomicBoolean(false);
        private volatile ConsultStreamGateway.UpstreamStream upstream;
        private volatile ScheduledFuture<?> heartbeat;
        private volatile long lastFrameAt = System.currentTimeMillis();
        private volatile long lastDbCheckAt = System.currentTimeMillis();

        private Execution(
                Long userId,
                String requestId,
                ConsultAskRequest record,
                ConsultSession session,
                ConsultMessage userMessage,
                AiConsultGatewayRequest gatewayRequest,
                ConsultStreamSink sink,
                String slotId,
                int attemptNo
        ) {
            this.userId = userId;
            this.requestId = requestId;
            this.record = record;
            this.session = session;
            this.userMessage = userMessage;
            this.gatewayRequest = gatewayRequest;
            this.sink = sink;
            this.slotId = slotId;
            this.attemptNo = attemptNo;
        }
    }
}
