package com.aihealth.module.consult.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.consult.client.AiConsultGatewayClient;
import com.aihealth.module.consult.client.AiConsultGatewayRequest;
import com.aihealth.module.consult.client.AiConsultGatewayResponse;
import com.aihealth.module.consult.client.AiVoiceGatewayClient;
import com.aihealth.module.consult.dto.ConsultAskDTO;
import com.aihealth.module.consult.entity.ConsultAskRequest;
import com.aihealth.module.consult.entity.ConsultMessage;
import com.aihealth.module.consult.entity.ConsultMessageAttachment;
import com.aihealth.module.consult.entity.ConsultSession;
import com.aihealth.module.consult.enums.ConsultAskStatus;
import com.aihealth.module.consult.mapper.ConsultMessageAttachmentMapper;
import com.aihealth.module.consult.mapper.ConsultMessageMapper;
import com.aihealth.module.consult.mapper.ConsultSessionMapper;
import com.aihealth.module.consult.service.AudioMetaInspector;
import com.aihealth.module.consult.service.ConsultAskRequestService;
import com.aihealth.module.consult.service.ConsultGatewayContextAssembler;
import com.aihealth.module.consult.service.ConsultGatewayContextAssembler.Preflight;
import com.aihealth.module.consult.service.ConsultReplyAssembler;
import com.aihealth.module.consult.service.ConsultReplyAssembler.AssembledReply;
import com.aihealth.module.consult.service.ConsultService;
import com.aihealth.module.consult.service.ConsultTextRateLimiter;
import com.aihealth.module.consult.service.DailyHealthTipCache;
import com.aihealth.module.consult.service.VoiceRateLimiter;
import com.aihealth.module.consult.vo.ConsultAttachmentVO;
import com.aihealth.module.consult.vo.ConsultHomeVO;
import com.aihealth.module.consult.vo.ConsultMessageVO;
import com.aihealth.module.consult.vo.ConsultReplyVO;
import com.aihealth.module.consult.vo.ConsultSessionVO;
import com.aihealth.module.consult.vo.ConsultSummaryCardVO;
import com.aihealth.module.consult.vo.DailyTipVO;
import com.aihealth.module.consult.vo.VoiceTranscribeVO;
import com.aihealth.module.health.service.HealthDataService;
import com.aihealth.module.library.service.HealthLibraryService;
import com.aihealth.module.library.vo.HealthDocVO;
import com.aihealth.module.library.vo.HealthFileVO;
import com.aihealth.module.profile.service.HealthProfileService;
import com.aihealth.module.profile.vo.HealthArchiveVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.ObjectMapper;

/**
 * 患者端 AI 健康问诊核心业务实现类
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Slf4j
@Service
public class ConsultServiceImpl implements ConsultService {

    /** 单次提问最多允许关联的资料与附件总数 */
    private static final int MAX_TOTAL_ATTACHMENTS = 5;

    /** 无配置时默认展示的每日药物小常识 */
    private static final DailyTipVO FALLBACK_DAILY_TIP = new DailyTipVO(
            0L,
            "合理用药小贴士：避免同类退热镇痛药叠加使用",
            "服用复方感冒药或解热镇痛药前请仔细核对成分表，避免重复摄入相同成分增加胃肠或肝肾负担。",
            "科普资料库（健康参考）"
    );

    /** 无配置时默认展示的推荐提问列表 */
    private static final List<String> FALLBACK_QUICK_PROMPTS = List.of(
            "出现咽喉不适时居家护理需要注意什么？",
            "如何看懂血常规检查单里的常见指标？",
            "日常测量家庭血压有哪些规范步骤？"
    );

    private final ConsultSessionMapper consultSessionMapper;
    private final ConsultMessageMapper consultMessageMapper;
    private final ConsultMessageAttachmentMapper attachmentMapper;
    private final DailyHealthTipCache dailyHealthTipCache;
    private final HealthProfileService healthProfileService;
    private final HealthLibraryService healthLibraryService;
    private final HealthDataService healthDataService;
    private final AiConsultGatewayClient aiConsultGatewayClient;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;
    private final VoiceRateLimiter voiceRateLimiter;
    private final AudioMetaInspector audioMetaInspector;
    private final AiVoiceGatewayClient aiVoiceGatewayClient;
    private final ConsultGatewayContextAssembler contextAssembler;
    private final ConsultAskRequestService askRequestService;
    private final ConsultTextRateLimiter consultTextRateLimiter;

    @Autowired
    public ConsultServiceImpl(
            ConsultSessionMapper consultSessionMapper,
            ConsultMessageMapper consultMessageMapper,
            ConsultMessageAttachmentMapper attachmentMapper,
            DailyHealthTipCache dailyHealthTipCache,
            HealthProfileService healthProfileService,
            HealthLibraryService healthLibraryService,
            HealthDataService healthDataService,
            AiConsultGatewayClient aiConsultGatewayClient,
            ObjectMapper objectMapper,
            TransactionTemplate transactionTemplate,
            VoiceRateLimiter voiceRateLimiter,
            AudioMetaInspector audioMetaInspector,
            AiVoiceGatewayClient aiVoiceGatewayClient,
            ConsultGatewayContextAssembler contextAssembler,
            ConsultAskRequestService askRequestService,
            ConsultTextRateLimiter consultTextRateLimiter
    ) {
        this.consultSessionMapper = consultSessionMapper;
        this.consultMessageMapper = consultMessageMapper;
        this.attachmentMapper = attachmentMapper;
        this.dailyHealthTipCache = dailyHealthTipCache;
        this.healthProfileService = healthProfileService;
        this.healthLibraryService = healthLibraryService;
        this.healthDataService = healthDataService;
        this.aiConsultGatewayClient = aiConsultGatewayClient;
        this.objectMapper = objectMapper;
        this.transactionTemplate = transactionTemplate;
        this.voiceRateLimiter = voiceRateLimiter;
        this.audioMetaInspector = audioMetaInspector;
        this.aiVoiceGatewayClient = aiVoiceGatewayClient;
        this.contextAssembler = contextAssembler;
        this.askRequestService = askRequestService;
        this.consultTextRateLimiter = consultTextRateLimiter;
    }

    /**
     * 获取问一问首页推荐提问、每日药物小常识与档案读取授权状态
     *
     * @param currentUserId 当前登录用户 ID
     * @return 首页初始化视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public ConsultHomeVO getHome(Long currentUserId) {
        DailyTipVO dailyTipVO = dailyHealthTipCache.getTodayDailyTip(LocalDate.now())
                .orElse(FALLBACK_DAILY_TIP);

        List<String> cachedPrompts = dailyHealthTipCache.getEnabledQuickPrompts();
        List<String> quickPrompts = cachedPrompts.isEmpty()
                ? FALLBACK_QUICK_PROMPTS
                : cachedPrompts;

        HealthArchiveVO archive = healthProfileService.getHealthArchive(currentUserId);
        boolean aiReadAuthorized = archive.basicInfo() != null && archive.basicInfo().aiReadAuthorized();
        String warningSummary = healthDataService.getLatestUnreadWarningSummary(currentUserId);

        return new ConsultHomeVO(warningSummary, dailyTipVO, quickPrompts, aiReadAuthorized);
    }

    /**
     * 上传问一问临时附件（委托健康资料库服务完成安全校验与落盘）
     *
     * @param currentUserId 当前登录用户 ID
     * @param file          上传文件流
     * @param originalName  可选原始文件名
     * @return 附件信息视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public HealthFileVO uploadTempFile(Long currentUserId, MultipartFile file, String originalName) {
        return healthLibraryService.uploadConsultTempFile(currentUserId, file, originalName);
    }

    /**
     * 删除未发送的问一问临时附件
     *
     * @param currentUserId 当前登录用户 ID
     * @param fileId        附件 ID
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public void deleteTempFile(Long currentUserId, Long fileId) {
        healthLibraryService.deleteConsultTempFile(currentUserId, fileId);
    }

    /**
     * 发起 AI 健康提问或症状/病历分析（强校验本人资料归属权并落库多轮对话）
     *
     * @param currentUserId 当前登录用户 ID
     * @param dto           提问请求参数
     * @return AI 同步健康参考返回
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public ConsultReplyVO ask(Long currentUserId, ConsultAskDTO dto) {
        String question = dto.question() == null ? "" : dto.question().trim();
        if (question.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请先输入您的健康问题");
        }

        List<Long> docIds = dto.attachedDocIds() == null ? List.of() : dto.attachedDocIds();
        List<Long> fileIds = dto.attachedFileIds() == null ? List.of() : dto.attachedFileIds();
        if (docIds.size() + fileIds.size() > MAX_TOTAL_ATTACHMENTS) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "单次提问最多关联 5 份健康资料或附件");
        }
        String requestId = dto.clientRequestId() == null || dto.clientRequestId().isBlank()
                ? null
                : dto.clientRequestId().trim();
        boolean retry = Boolean.TRUE.equals(dto.retry());
        String payloadHash = requestId == null
                ? null
                : askRequestService.payloadHash(dto.sessionId(), dto.sessionType(), question, docIds, fileIds);

        // 1、已有请求：完成态直接回放，处理中或未显式重试直接拒绝
        ConsultAskRequest retryRecord = null;
        if (requestId != null) {
            Optional<ConsultAskRequest> existingOpt = askRequestService.find(currentUserId, requestId);
            if (existingOpt.isPresent()) {
                ConsultAskRequest existing = existingOpt.get();
                if (!Objects.equals(existing.getPayloadHash(), payloadHash)) {
                    throw new BusinessException(ErrorCode.CONFLICT);
                }
                if (ConsultAskStatus.COMPLETED.matches(existing.getStatus())) {
                    return askRequestService.replay(currentUserId, existing);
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
        }

        // 2、事务外预检与频控：校验资料附件归属、档案授权并扣减文本提问配额
        Preflight preflight;
        try {
            preflight = contextAssembler.preflight(currentUserId, dto.sessionType(), docIds, fileIds);
            consultTextRateLimiter.checkAndConsumeMinuteQuota(currentUserId);
        } catch (RuntimeException ex) {
            if (retryRecord != null) {
                askRequestService.markFailed(retryRecord.getId(), retryRecord.getAttemptNo());
            }
            throw ex;
        }

        // 3、首事务：新请求认领并保存用户消息；显式重试复用原消息，不重复落库
        ConsultAskRequest retryTarget = retryRecord;
        PreparedAskContext prepared;
        if (retryTarget != null) {
            prepared = prepareRetryContext(currentUserId, retryTarget);
        } else {
            try {
                prepared = transactionTemplate.execute(status -> {
                    LocalDateTime now = LocalDateTime.now();
                    ConsultAskRequest record = requestId == null
                            ? null
                            : askRequestService.insertProcessing(currentUserId, requestId, payloadHash, 1);
                    boolean isNewSession = dto.sessionId() == null;
                    ConsultSession session;
                    if (isNewSession) {
                        session = ConsultSession.create(
                                currentUserId, buildSessionTitle(question), preflight.sessionType().name(), now);
                        consultSessionMapper.insert(session);
                    } else {
                        session = requireOwnedSession(currentUserId, dto.sessionId());
                    }
                    List<AiConsultGatewayRequest.HistoryItem> history = isNewSession
                            ? List.of()
                            : contextAssembler.loadHistoryBefore(session.getId(), currentUserId, null);

                    ConsultMessage userMessage = ConsultMessage.ofUser(session.getId(), currentUserId, question, now);
                    consultMessageMapper.insert(userMessage);

                    saveMessageAttachments(
                            currentUserId, userMessage.getId(), preflight.ownedDocs(), preflight.ownedFiles(), now);
                    if (!preflight.ownedFiles().isEmpty()) {
                        List<Long> boundFileIds = preflight.ownedFiles().stream().map(HealthFileVO::fileId).toList();
                        healthLibraryService.markConsultFilesBound(currentUserId, boundFileIds, userMessage.getId());
                    }

                    consultSessionMapper.update(
                            null,
                            new LambdaUpdateWrapper<ConsultSession>()
                                    .eq(ConsultSession::getId, session.getId())
                                    .eq(ConsultSession::getUserId, currentUserId)
                                    .setSql("message_count = message_count + 1")
                                    .set(ConsultSession::getLastActiveAt, now)
                                    .set(ConsultSession::getUpdatedAt, now)
                    );
                    if (record != null) {
                        askRequestService.updatePrepared(record.getId(), session.getId(), userMessage.getId());
                        record.setSessionId(session.getId());
                        record.setUserMessageId(userMessage.getId());
                    }
                    return new PreparedAskContext(session, userMessage, history, record, 1);
                });
            } catch (DuplicateKeyException ex) {
                ConsultAskRequest concurrent = askRequestService.find(currentUserId, requestId).orElse(null);
                if (concurrent == null) {
                    throw new BusinessException(ErrorCode.INTERNAL_ERROR, "保存提问记录失败，请稍后重试");
                }
                if (!Objects.equals(concurrent.getPayloadHash(), payloadHash)) {
                    throw new BusinessException(ErrorCode.CONFLICT);
                }
                if (ConsultAskStatus.COMPLETED.matches(concurrent.getStatus())) {
                    return askRequestService.replay(currentUserId, concurrent);
                }
                throw new BusinessException(ErrorCode.REQUEST_PROCESSING);
            }
        }
        if (prepared == null) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "保存提问记录失败，请稍后重试");
        }

        // 4、事务外调用 AI 网关（耗时操作不占用数据库连接池）
        Preflight effective = new Preflight(
                preflight.ownedDocs(),
                preflight.ownedFiles(),
                com.aihealth.module.consult.enums.ConsultSessionType.resolveOrDefault(prepared.session().getSessionType()),
                preflight.profileSummary()
        );
        AiConsultGatewayRequest gatewayReq = contextAssembler.buildRequest(
                currentUserId, effective, question, prepared.history(), docIds, fileIds);

        long startNs = System.nanoTime();
        AiConsultGatewayResponse gatewayResp;
        try {
            gatewayResp = aiConsultGatewayClient.consult(gatewayReq);
        } catch (RuntimeException ex) {
            if (prepared.record() != null) {
                askRequestService.markFailed(prepared.record().getId(), prepared.attemptNo());
            }
            throw ex;
        }
        int latencyMs = (int) Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);

        // 5、统一规范化回复，并在幂等记录存在时通过短事务 2 原子保存
        AssembledReply assembled = ConsultReplyAssembler.assemble(gatewayResp);
        LocalDateTime replyTime = LocalDateTime.now();
        ConsultMessage aiMessage = ConsultMessage.ofAssistant(
                prepared.session().getId(),
                currentUserId,
                assembled.answerText(),
                assembled.replyType(),
                serializeSummaryCard(assembled.summaryCard()),
                assembled.urgentNotice(),
                assembled.disclaimer(),
                gatewayResp.provider(),
                latencyMs,
                replyTime
        );
        if (prepared.record() != null) {
            ConsultMessage saved = askRequestService.saveCompleted(
                    currentUserId, prepared.record().getId(), prepared.attemptNo(), aiMessage, replyTime);
            if (saved == null) {
                ConsultAskRequest current = askRequestService.find(currentUserId, requestId).orElse(null);
                if (current != null && ConsultAskStatus.COMPLETED.matches(current.getStatus())) {
                    return askRequestService.replay(currentUserId, current);
                }
                throw new BusinessException(ErrorCode.REQUEST_CANCELLED);
            }
            log.info("AI 健康问答完成: userId={}, sessionId={}, msgId={}, replyType={}, provider={}, latencyMs={}",
                    currentUserId, prepared.session().getId(), saved.getId(),
                    assembled.replyType(), saved.getAiProvider(), saved.getLatencyMs());
            return buildReplyVO(prepared, saved, assembled, gatewayResp.degraded(), replyTime, requestId);
        }

        ConsultMessage saved = transactionTemplate.execute(status -> {
            consultMessageMapper.insert(aiMessage);
            consultSessionMapper.update(
                    null,
                    new LambdaUpdateWrapper<ConsultSession>()
                            .eq(ConsultSession::getId, prepared.session().getId())
                            .eq(ConsultSession::getUserId, currentUserId)
                            .setSql("message_count = message_count + 1")
                            .set(ConsultSession::getLastMessagePreview, abbreviate(assembled.answerText(), 80))
                            .set(ConsultSession::getLastActiveAt, replyTime)
                            .set(ConsultSession::getUpdatedAt, replyTime)
            );
            return aiMessage;
        });
        if (saved == null) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "保存健康参考回复失败，请稍后重试");
        }
        log.info("AI 健康问答完成: userId={}, sessionId={}, msgId={}, replyType={}, provider={}, latencyMs={}",
                currentUserId, prepared.session().getId(), saved.getId(),
                assembled.replyType(), saved.getAiProvider(), saved.getLatencyMs());
        return buildReplyVO(prepared, saved, assembled, gatewayResp.degraded(), replyTime, requestId);
    }

    /**
     * 显式重试准备：复用原会话与用户消息，不重复落库、绑定附件或计数
     *
     * @param currentUserId 当前登录用户 ID
     * @param record        已受理重试的请求记录
     * @return 首事务上下文
     * @author xiaoqi
     * @date 2026-12-16
     */
    private PreparedAskContext prepareRetryContext(Long currentUserId, ConsultAskRequest record) {
        ConsultSession session = requireOwnedSession(currentUserId, record.getSessionId());
        ConsultMessage userMessage = consultMessageMapper.selectById(record.getUserMessageId());
        if (userMessage == null || !currentUserId.equals(userMessage.getUserId())) {
            askRequestService.markFailed(record.getId(), record.getAttemptNo());
            throw new BusinessException(ErrorCode.BAD_REQUEST, "原提问记录不可用，请重新发起提问");
        }
        List<AiConsultGatewayRequest.HistoryItem> history =
                contextAssembler.loadHistoryBefore(session.getId(), currentUserId, userMessage.getId());
        int attemptNo = record.getAttemptNo() == null ? 1 : record.getAttemptNo();
        return new PreparedAskContext(session, userMessage, history, record, attemptNo);
    }

    /**
     * 构建同步问诊返回视图
     *
     * @param prepared   首事务上下文
     * @param saved      已保存的 AI 回复消息
     * @param assembled  规范化回复字段
     * @param degraded   是否为安全降级
     * @param replyTime  回复时间
     * @param requestId  请求标识（旧客户端为空）
     * @return 完整回复视图
     * @author xiaoqi
     * @date 2026-12-16
     */
    private ConsultReplyVO buildReplyVO(
            PreparedAskContext prepared,
            ConsultMessage saved,
            AssembledReply assembled,
            boolean degraded,
            LocalDateTime replyTime,
            String requestId
    ) {
        return ConsultReplyVO.builder()
                .sessionId(prepared.session().getId())
                .userMessageId(prepared.userMessage().getId())
                .messageId(saved.getId())
                .sessionTitle(prepared.session().getTitle())
                .sessionType(prepared.session().getSessionType())
                .replyType(assembled.replyType())
                .answerText(assembled.answerText())
                .summaryCard(assembled.summaryCard())
                .urgentNotice(assembled.urgentNotice())
                .disclaimer(assembled.disclaimer())
                .degraded(degraded)
                .createdAt(DateTimeUtil.formatDateTime(replyTime))
                .requestId(requestId)
                .quickReplies(assembled.quickReplies())
                .build();
    }

    /** 首事务输出的会话、消息、历史与幂等记录上下文 */
    private record PreparedAskContext(
            ConsultSession session,
            ConsultMessage userMessage,
            List<AiConsultGatewayRequest.HistoryItem> history,
            ConsultAskRequest record,
            int attemptNo
    ) {
    }

    /**
     * 分页查询当前用户的历史问诊会话列表
     *
     * @param currentUserId 当前登录用户 ID
     * @param pageNum       页码
     * @param pageSize      每页大小
     * @return 分页会话结果
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public PageVO<ConsultSessionVO> listSessions(Long currentUserId, int pageNum, int pageSize) {
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.max(1, Math.min(50, pageSize));

        Page<ConsultSession> pageReq = new Page<>(safePageNum, safePageSize);
        Page<ConsultSession> pageRes = consultSessionMapper.selectPage(
                pageReq,
                new LambdaQueryWrapper<ConsultSession>()
                        .eq(ConsultSession::getUserId, currentUserId)
                        .orderByDesc(ConsultSession::getLastActiveAt, ConsultSession::getId)
        );

        List<ConsultSessionVO> list = pageRes.getRecords().stream()
                .map(ConsultSessionVO::from)
                .toList();

        return new PageVO<>(list, pageRes.getTotal(), safePageNum, safePageSize);
    }

    /**
     * 获取指定会话的历史消息明细（校验本人归属权）
     *
     * @param currentUserId 当前登录用户 ID
     * @param sessionId     会话 ID
     * @return 消息明细列表
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public List<ConsultMessageVO> listSessionMessages(Long currentUserId, Long sessionId) {
        requireOwnedSession(currentUserId, sessionId);

        List<ConsultMessage> messages = consultMessageMapper.selectList(
                new LambdaQueryWrapper<ConsultMessage>()
                        .eq(ConsultMessage::getSessionId, sessionId)
                        .eq(ConsultMessage::getUserId, currentUserId)
                        .orderByAsc(ConsultMessage::getId)
        );
        if (messages.isEmpty()) {
            return List.of();
        }

        List<Long> msgIds = messages.stream().map(ConsultMessage::getId).toList();
        Map<Long, List<ConsultAttachmentVO>> attachMap = attachmentMapper.selectList(
                        new LambdaQueryWrapper<ConsultMessageAttachment>()
                                .eq(ConsultMessageAttachment::getUserId, currentUserId)
                                .in(ConsultMessageAttachment::getMessageId, msgIds)
                                .orderByAsc(ConsultMessageAttachment::getId)
                ).stream()
                .collect(Collectors.groupingBy(
                        ConsultMessageAttachment::getMessageId,
                        Collectors.mapping(ConsultAttachmentVO::from, Collectors.toList())
                ));

        return messages.stream()
                .map(m -> ConsultMessageVO.from(
                        m,
                        attachMap.getOrDefault(m.getId(), Collections.emptyList()),
                        deserializeSummaryCard(m.getSummaryCardJson())
                ))
                .toList();
    }

    /**
     * 逻辑删除当前用户的指定问诊会话
     *
     * @param currentUserId 当前登录用户 ID
     * @param sessionId     会话 ID
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public void deleteSession(Long currentUserId, Long sessionId) {
        ConsultSession session = requireOwnedSession(currentUserId, sessionId);
        consultSessionMapper.deleteById(session.getId());
    }

    private ConsultSession requireOwnedSession(Long currentUserId, Long sessionId) {
        ConsultSession session = consultSessionMapper.selectById(sessionId);
        if (session == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "问诊会话不存在或已被删除");
        }
        if (!Objects.equals(session.getUserId(), currentUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问他人的问诊会话");
        }
        return session;
    }

    private void saveMessageAttachments(
            Long currentUserId,
            Long messageId,
            List<HealthDocVO> docs,
            List<HealthFileVO> files,
            LocalDateTime now
    ) {
        for (HealthDocVO doc : docs) {
            attachmentMapper.insert(ConsultMessageAttachment.ofLibraryDoc(
                    messageId, currentUserId, doc.id(), abbreviate(doc.title(), 128), now
            ));
        }
        for (HealthFileVO file : files) {
            attachmentMapper.insert(ConsultMessageAttachment.ofUploadFile(
                    messageId, currentUserId, file.fileId(), abbreviate(file.fileName(), 128), now
            ));
        }
    }

    private String serializeSummaryCard(ConsultSummaryCardVO card) {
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

    private ConsultSummaryCardVO deserializeSummaryCard(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, ConsultSummaryCardVO.class);
        } catch (Exception ex) {
            log.warn("反序列化参考卡片失败: {}", ex.getMessage());
            return null;
        }
    }

    private String buildSessionTitle(String question) {
        return abbreviate(question.replaceAll("\\s+", " "), 24);
    }

    private String abbreviate(String text, int maxLen) {
        if (text == null) {
            return "";
        }
        if (text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen) + "...";
    }

    /**
     * AI 问诊语音整段转文字兜底实现（限流 + 内存音频头与时长校验 + 内存直传 AI 服务）
     *
     * @param currentUserId 当前登录用户 ID
     * @param file          上传音频文件
     * @param durationSec   客户端提示时长
     * @return 结构化转写结果
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Override
    public VoiceTranscribeVO transcribeVoice(Long currentUserId, MultipartFile file, Integer durationSec) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请上传有效的语音音频文件");
        }
        if (file.getSize() > AudioMetaInspector.MAX_AUDIO_SIZE_BYTES) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "语音文件大小不能超过 5MB");
        }
        // 1、校验单用户每分钟 10 次语音转写配额
        voiceRateLimiter.checkAndConsumeMinuteQuota(currentUserId);

        // 2、读取内存字节并解析魔数与真实音频时长（禁止落盘）
        byte[] audioBytes;
        try {
            audioBytes = file.getBytes();
        } catch (IOException ex) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "读取语音文件失败，请重试");
        }
        AudioMetaInspector.InspectedAudio inspected = audioMetaInspector.inspect(
                audioBytes,
                file.getOriginalFilename(),
                durationSec
        );

        // 3、内存直传 ai-service 获取识别文本（异常直接抛出，绝不静默伪造）
        String safeFilename = file.getOriginalFilename() == null || file.getOriginalFilename().isBlank()
                ? "voice." + inspected.format()
                : file.getOriginalFilename();
        return aiVoiceGatewayClient.transcribe(audioBytes, safeFilename, inspected.durationSec());
    }
}
