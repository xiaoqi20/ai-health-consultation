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
import com.aihealth.module.consult.entity.ConsultMessage;
import com.aihealth.module.consult.entity.ConsultMessageAttachment;
import com.aihealth.module.consult.entity.ConsultSession;
import com.aihealth.module.consult.enums.ConsultReplyType;
import com.aihealth.module.consult.enums.ConsultSessionType;
import com.aihealth.module.consult.mapper.ConsultMessageAttachmentMapper;
import com.aihealth.module.consult.mapper.ConsultMessageMapper;
import com.aihealth.module.consult.mapper.ConsultSessionMapper;
import com.aihealth.module.consult.service.AudioMetaInspector;
import com.aihealth.module.consult.service.ConsultService;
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
import com.aihealth.module.profile.vo.AllergyItemVO;
import com.aihealth.module.profile.vo.BasicInfoVO;
import com.aihealth.module.profile.vo.ChronicDiseaseVO;
import com.aihealth.module.profile.vo.FamilyHistoryVO;
import com.aihealth.module.profile.vo.HealthArchiveVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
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
            AiVoiceGatewayClient aiVoiceGatewayClient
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

        // 1、事务外预检：校验所关联资料库、临时附件归属权与用户健康档案授权状态
        List<HealthDocVO> ownedDocs = healthLibraryService.listOwnedDocsByIds(currentUserId, docIds);
        List<HealthFileVO> ownedFiles = healthLibraryService.listOwnedConsultFilesByIds(currentUserId, fileIds);
        ConsultSessionType requestedType = ConsultSessionType.resolveOrDefault(dto.sessionType());
        if (requestedType == ConsultSessionType.GENERAL_QA && (!ownedDocs.isEmpty() || !ownedFiles.isEmpty())) {
            requestedType = ConsultSessionType.RECORD_ANALYSIS;
        }
        HealthArchiveVO archive = healthProfileService.getHealthArchive(currentUserId);
        AiConsultGatewayRequest.ProfileSummary profileSummary = toProfileSummaryIfAuthorized(archive);

        // 2、短事务 1：保存用户提问、附件快照并原子递增消息计数（完成后立即释放数据库连接）
        ConsultSessionType finalSessionType = requestedType;
        PreparedAskContext prepared = transactionTemplate.execute(status -> {
            LocalDateTime now = LocalDateTime.now();
            boolean isNewSession = dto.sessionId() == null;
            ConsultSession session;
            if (isNewSession) {
                session = ConsultSession.create(currentUserId, buildSessionTitle(question), finalSessionType.name(), now);
                consultSessionMapper.insert(session);
            } else {
                session = requireOwnedSession(currentUserId, dto.sessionId());
            }

            List<AiConsultGatewayRequest.HistoryItem> history = isNewSession
                    ? List.of()
                    : loadRecentHistory(session.getId(), currentUserId);

            ConsultMessage userMessage = ConsultMessage.ofUser(session.getId(), currentUserId, question, now);
            consultMessageMapper.insert(userMessage);

            saveMessageAttachments(currentUserId, userMessage.getId(), ownedDocs, ownedFiles, now);
            if (!ownedFiles.isEmpty()) {
                List<Long> boundFileIds = ownedFiles.stream().map(HealthFileVO::fileId).toList();
                healthLibraryService.markConsultFilesBound(currentUserId, boundFileIds, userMessage.getId());
            }

            // 用数据库原子自增代替内存读改写，防止同一会话并发提问丢失计数
            consultSessionMapper.update(
                    null,
                    new LambdaUpdateWrapper<ConsultSession>()
                            .eq(ConsultSession::getId, session.getId())
                            .eq(ConsultSession::getUserId, currentUserId)
                            .setSql("message_count = message_count + 1")
                            .set(ConsultSession::getLastActiveAt, now)
                            .set(ConsultSession::getUpdatedAt, now)
            );
            return new PreparedAskContext(session, userMessage, history);
        });
        if (prepared == null) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "保存提问记录失败，请稍后重试");
        }

        // 3、事务外调用 AI 网关（耗时操作不占用数据库连接池，透传提取文本与受控文件路径）
        List<AiConsultGatewayRequest.DocContext> docContexts = buildDocContexts(currentUserId, docIds, ownedDocs);
        List<AiConsultGatewayRequest.FileContext> fileContexts = buildFileContexts(currentUserId, fileIds, ownedFiles);

        AiConsultGatewayRequest gatewayReq = new AiConsultGatewayRequest(
                currentUserId,
                finalSessionType.name(),
                question,
                prepared.history(),
                profileSummary,
                docContexts,
                fileContexts
        );

        long startNs = System.nanoTime();
        AiConsultGatewayResponse gatewayResp = aiConsultGatewayClient.consult(gatewayReq);
        int latencyMs = (int) Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);

        // 4、短事务 2：保存 AI 回复并原子递增消息计数、刷新会话摘要
        LocalDateTime replyTime = LocalDateTime.now();
        String rawUrgent = gatewayResp.urgentNotice() == null ? "" : gatewayResp.urgentNotice().trim();
        ConsultReplyType replyType = ConsultReplyType.resolveOrFallback(
                gatewayResp.replyType(),
                gatewayResp.summaryCard(),
                rawUrgent
        );
        ConsultSummaryCardVO finalCard = replyType == ConsultReplyType.ANALYSIS ? gatewayResp.summaryCard() : null;
        if (replyType == ConsultReplyType.ANALYSIS && finalCard == null) {
            replyType = ConsultReplyType.TEXT;
        }
        String finalUrgentNotice = replyType == ConsultReplyType.URGENT
                ? (!rawUrgent.isBlank() ? rawUrgent : AiConsultGatewayClient.HIGH_RISK_URGENT_NOTICE)
                : "";
        String finalReplyType = replyType.name();
        String cardJson = serializeSummaryCard(finalCard);
        String disclaimer = (gatewayResp.disclaimer() == null || gatewayResp.disclaimer().isBlank())
                ? AiConsultGatewayClient.STANDARD_DISCLAIMER
                : gatewayResp.disclaimer();

        ConsultMessage aiMessage = transactionTemplate.execute(status -> {
            ConsultMessage savedReply = ConsultMessage.ofAssistant(
                    prepared.session().getId(),
                    currentUserId,
                    gatewayResp.answerText(),
                    finalReplyType,
                    cardJson,
                    finalUrgentNotice,
                    disclaimer,
                    gatewayResp.provider(),
                    latencyMs,
                    replyTime
            );
            consultMessageMapper.insert(savedReply);

            consultSessionMapper.update(
                    null,
                    new LambdaUpdateWrapper<ConsultSession>()
                            .eq(ConsultSession::getId, prepared.session().getId())
                            .eq(ConsultSession::getUserId, currentUserId)
                            .setSql("message_count = message_count + 1")
                            .set(ConsultSession::getLastMessagePreview, abbreviate(gatewayResp.answerText(), 80))
                            .set(ConsultSession::getLastActiveAt, replyTime)
                            .set(ConsultSession::getUpdatedAt, replyTime)
            );
            return savedReply;
        });
        if (aiMessage == null) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "保存健康参考回复失败，请稍后重试");
        }

        log.info("AI 健康问答完成: userId={}, sessionId={}, msgId={}, replyType={}, provider={}, latencyMs={}",
                currentUserId, prepared.session().getId(), aiMessage.getId(), finalReplyType, aiMessage.getAiProvider(), latencyMs);

        return ConsultReplyVO.builder()
                .sessionId(prepared.session().getId())
                .userMessageId(prepared.userMessage().getId())
                .messageId(aiMessage.getId())
                .sessionTitle(prepared.session().getTitle())
                .sessionType(prepared.session().getSessionType())
                .replyType(finalReplyType)
                .answerText(gatewayResp.answerText())
                .summaryCard(finalCard)
                .urgentNotice(finalUrgentNotice)
                .disclaimer(disclaimer)
                .degraded(gatewayResp.degraded())
                .createdAt(DateTimeUtil.formatDateTime(replyTime))
                .build();
    }

    /** 短事务 1 输出的会话与用户消息上下文 */
    private record PreparedAskContext(
            ConsultSession session,
            ConsultMessage userMessage,
            List<AiConsultGatewayRequest.HistoryItem> history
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

    private List<AiConsultGatewayRequest.DocContext> buildDocContexts(
            Long currentUserId,
            List<Long> docIds,
            List<HealthDocVO> fallbackDocs
    ) {
        if (fallbackDocs == null || fallbackDocs.isEmpty()) {
            return List.of();
        }
        List<HealthLibraryService.OwnedDocConsultContext> contexts =
                healthLibraryService.listOwnedDocContextsByIds(currentUserId, docIds);
        if (contexts != null && !contexts.isEmpty()) {
            return contexts.stream()
                    .map(c -> new AiConsultGatewayRequest.DocContext(
                            c.docId(),
                            c.title(),
                            c.docTypeLabel(),
                            c.visitDate(),
                            c.remark(),
                            c.ocrText(),
                            c.files() == null ? List.of() : c.files().stream()
                                    .map(f -> new AiConsultGatewayRequest.FileContext(
                                            f.fileId(), f.fileName(), f.fileType(), f.filePath(), f.mimeType()))
                                    .toList()
                    ))
                    .toList();
        }
        return fallbackDocs.stream()
                .map(d -> new AiConsultGatewayRequest.DocContext(
                        d.id(), d.title(), d.docTypeLabel(), d.visitDate(), d.remark()))
                .toList();
    }

    private List<AiConsultGatewayRequest.FileContext> buildFileContexts(
            Long currentUserId,
            List<Long> fileIds,
            List<HealthFileVO> fallbackFiles
    ) {
        if (fallbackFiles == null || fallbackFiles.isEmpty()) {
            return List.of();
        }
        List<HealthLibraryService.OwnedFileConsultContext> contexts =
                healthLibraryService.listOwnedConsultFileContextsByIds(currentUserId, fileIds);
        if (contexts != null && !contexts.isEmpty()) {
            return contexts.stream()
                    .map(f -> new AiConsultGatewayRequest.FileContext(
                            f.fileId(), f.fileName(), f.fileType(), f.filePath(), f.mimeType()))
                    .toList();
        }
        return fallbackFiles.stream()
                .map(f -> new AiConsultGatewayRequest.FileContext(
                        f.fileId(), f.fileName(), f.fileType()))
                .toList();
    }

    private List<AiConsultGatewayRequest.HistoryItem> loadRecentHistory(Long sessionId, Long currentUserId) {
        List<ConsultMessage> recent = consultMessageMapper.selectList(
                new LambdaQueryWrapper<ConsultMessage>()
                        .eq(ConsultMessage::getSessionId, sessionId)
                        .eq(ConsultMessage::getUserId, currentUserId)
                        .orderByDesc(ConsultMessage::getId)
                        .last("LIMIT 6")
        );
        if (recent.isEmpty()) {
            return List.of();
        }
        List<ConsultMessage> chronological = new ArrayList<>(recent);
        Collections.reverse(chronological);
        return chronological.stream()
                .map(m -> new AiConsultGatewayRequest.HistoryItem(m.getRole(), abbreviate(m.getContent(), 300)))
                .toList();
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

    /**
     * 当用户已授权且档案包含有效健康信息时构造脱敏摘要，空档案返回 null 防止误生成引用
     *
     * @param archive 当前用户完整健康档案视图
     * @return 脱敏健康档案摘要（未授权或档案全空时返回 null）
     * @author xiaoqi
     * @date 2026-12-01
     */
    private AiConsultGatewayRequest.ProfileSummary toProfileSummaryIfAuthorized(HealthArchiveVO archive) {
        if (archive == null || archive.basicInfo() == null || !archive.basicInfo().aiReadAuthorized()) {
            return null;
        }
        BasicInfoVO basic = archive.basicInfo();
        String gender = normalizeProfileMarker(basic.gender());
        String bloodType = normalizeProfileMarker(basic.bloodType());
        String heightCm = basic.heightCm() == null ? "" : basic.heightCm().toPlainString();
        String weightKg = basic.weightKg() == null ? "" : basic.weightKg().toPlainString();
        List<String> allergies = normalizeProfileItems(
                archive.allergies() == null ? null : archive.allergies().stream().map(AllergyItemVO::allergenName).toList()
        );
        List<String> chronics = normalizeProfileItems(
                archive.chronicDiseases() == null ? null : archive.chronicDiseases().stream().map(ChronicDiseaseVO::diseaseName).toList()
        );
        List<String> families = normalizeProfileItems(
                archive.familyHistories() == null ? null : archive.familyHistories().stream().map(FamilyHistoryVO::diseaseName).toList()
        );

        AiConsultGatewayRequest.ProfileSummary summary = new AiConsultGatewayRequest.ProfileSummary(
                gender,
                bloodType,
                heightCm,
                weightKg,
                allergies,
                chronics,
                families
        );
        return summary.hasMeaningfulContent() ? summary : null;
    }

    /**
     * 将性别或血型中的未填写占位值归一化为空字符串
     *
     * @param raw 原始枚举或文本值
     * @return 清洗后的有效文本（无效或占位值返回空串）
     * @author xiaoqi
     * @date 2026-12-07
     */
    private String normalizeProfileMarker(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String trimmed = raw.trim();
        if ("UNKNOWN".equalsIgnoreCase(trimmed) || "未知".equals(trimmed)) {
            return "";
        }
        return trimmed;
    }

    /**
     * 过滤病史或过敏史文本列表中的空值与纯空白项并去除首尾空格
     *
     * @param items 原始文本列表
     * @return 清洗后的非空不可变列表
     * @author xiaoqi
     * @date 2026-12-07
     */
    private List<String> normalizeProfileItems(List<String> items) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        return items.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(item -> !item.isEmpty())
                .toList();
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
