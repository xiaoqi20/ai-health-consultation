package com.aihealth.module.consult.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.consult.client.AiConsultGatewayClient;
import com.aihealth.module.consult.client.AiConsultGatewayRequest;
import com.aihealth.module.consult.client.AiConsultGatewayResponse;
import com.aihealth.module.consult.dto.ConsultAskDTO;
import com.aihealth.module.consult.entity.ConsultMessage;
import com.aihealth.module.consult.entity.ConsultMessageAttachment;
import com.aihealth.module.consult.entity.ConsultSession;
import com.aihealth.module.consult.entity.DailyHealthTip;
import com.aihealth.module.consult.enums.ConsultSessionType;
import com.aihealth.module.consult.mapper.ConsultMessageAttachmentMapper;
import com.aihealth.module.consult.mapper.ConsultMessageMapper;
import com.aihealth.module.consult.mapper.ConsultSessionMapper;
import com.aihealth.module.consult.mapper.DailyHealthTipMapper;
import com.aihealth.module.consult.service.ConsultService;
import com.aihealth.module.consult.vo.ConsultAttachmentVO;
import com.aihealth.module.consult.vo.ConsultHomeVO;
import com.aihealth.module.consult.vo.ConsultMessageVO;
import com.aihealth.module.consult.vo.ConsultReplyVO;
import com.aihealth.module.consult.vo.ConsultSessionVO;
import com.aihealth.module.consult.vo.ConsultSummaryCardVO;
import com.aihealth.module.consult.vo.DailyTipVO;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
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

    /** 标识每日药物小常识卡片 */
    private static final String TIP_TYPE_DAILY = "DAILY_TIP";

    /** 标识首页推荐提问标签 */
    private static final String TIP_TYPE_PROMPT = "QUICK_PROMPT";

    /** 标识已启用的运营内容 */
    private static final String TIP_STATUS_ENABLED = "ENABLED";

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
    private final DailyHealthTipMapper dailyHealthTipMapper;
    private final HealthProfileService healthProfileService;
    private final HealthLibraryService healthLibraryService;
    private final HealthDataService healthDataService;
    private final AiConsultGatewayClient aiConsultGatewayClient;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    public ConsultServiceImpl(
            ConsultSessionMapper consultSessionMapper,
            ConsultMessageMapper consultMessageMapper,
            ConsultMessageAttachmentMapper attachmentMapper,
            DailyHealthTipMapper dailyHealthTipMapper,
            HealthProfileService healthProfileService,
            HealthLibraryService healthLibraryService,
            HealthDataService healthDataService,
            AiConsultGatewayClient aiConsultGatewayClient,
            ObjectMapper objectMapper,
            TransactionTemplate transactionTemplate
    ) {
        this.consultSessionMapper = consultSessionMapper;
        this.consultMessageMapper = consultMessageMapper;
        this.attachmentMapper = attachmentMapper;
        this.dailyHealthTipMapper = dailyHealthTipMapper;
        this.healthProfileService = healthProfileService;
        this.healthLibraryService = healthLibraryService;
        this.healthDataService = healthDataService;
        this.aiConsultGatewayClient = aiConsultGatewayClient;
        this.objectMapper = objectMapper;
        this.transactionTemplate = transactionTemplate;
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
        LocalDate today = LocalDate.now();
        List<DailyHealthTip> dailyTips = dailyHealthTipMapper.selectList(
                new LambdaQueryWrapper<DailyHealthTip>()
                        .eq(DailyHealthTip::getTipType, TIP_TYPE_DAILY)
                        .eq(DailyHealthTip::getStatus, TIP_STATUS_ENABLED)
                        .and(w -> w.isNull(DailyHealthTip::getPublishDate)
                                .or()
                                .le(DailyHealthTip::getPublishDate, today))
                        .orderByDesc(DailyHealthTip::getPublishDate, DailyHealthTip::getId)
                        .last("LIMIT 1")
        );

        DailyTipVO dailyTipVO = dailyTips.isEmpty()
                ? FALLBACK_DAILY_TIP
                : DailyTipVO.from(dailyTips.get(0));

        List<DailyHealthTip> promptTips = dailyHealthTipMapper.selectList(
                new LambdaQueryWrapper<DailyHealthTip>()
                        .eq(DailyHealthTip::getTipType, TIP_TYPE_PROMPT)
                        .eq(DailyHealthTip::getStatus, TIP_STATUS_ENABLED)
                        .orderByAsc(DailyHealthTip::getSortOrder, DailyHealthTip::getId)
                        .last("LIMIT 6")
        );

        List<String> quickPrompts = promptTips.isEmpty()
                ? FALLBACK_QUICK_PROMPTS
                : promptTips.stream()
                        .map(DailyHealthTip::getTitle)
                        .filter(t -> t != null && !t.isBlank())
                        .toList();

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

        // 3、事务外调用 AI 网关（耗时操作不占用数据库连接池）
        AiConsultGatewayRequest gatewayReq = new AiConsultGatewayRequest(
                currentUserId,
                finalSessionType.name(),
                question,
                prepared.history(),
                profileSummary,
                ownedDocs.stream()
                        .map(d -> new AiConsultGatewayRequest.DocContext(
                                d.id(), d.title(), d.docTypeLabel(), d.visitDate(), d.remark()))
                        .toList(),
                ownedFiles.stream()
                        .map(f -> new AiConsultGatewayRequest.FileContext(
                                f.fileId(), f.fileName(), f.fileType()))
                        .toList()
        );

        long startNs = System.nanoTime();
        AiConsultGatewayResponse gatewayResp = aiConsultGatewayClient.consult(gatewayReq);
        int latencyMs = (int) Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);

        // 4、短事务 2：保存 AI 回复并原子递增消息计数、刷新会话摘要
        LocalDateTime replyTime = LocalDateTime.now();
        String cardJson = serializeSummaryCard(gatewayResp.summaryCard());
        String disclaimer = (gatewayResp.disclaimer() == null || gatewayResp.disclaimer().isBlank())
                ? AiConsultGatewayClient.STANDARD_DISCLAIMER
                : gatewayResp.disclaimer();

        ConsultMessage aiMessage = transactionTemplate.execute(status -> {
            ConsultMessage savedReply = ConsultMessage.ofAssistant(
                    prepared.session().getId(),
                    currentUserId,
                    gatewayResp.answerText(),
                    cardJson,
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

        log.info("AI 健康问答完成: userId={}, sessionId={}, msgId={}, provider={}, latencyMs={}",
                currentUserId, prepared.session().getId(), aiMessage.getId(), aiMessage.getAiProvider(), latencyMs);

        return ConsultReplyVO.builder()
                .sessionId(prepared.session().getId())
                .userMessageId(prepared.userMessage().getId())
                .messageId(aiMessage.getId())
                .sessionTitle(prepared.session().getTitle())
                .sessionType(prepared.session().getSessionType())
                .answerText(gatewayResp.answerText())
                .summaryCard(gatewayResp.summaryCard())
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

    private AiConsultGatewayRequest.ProfileSummary toProfileSummaryIfAuthorized(HealthArchiveVO archive) {
        if (archive == null || archive.basicInfo() == null || !archive.basicInfo().aiReadAuthorized()) {
            return null;
        }
        BasicInfoVO basic = archive.basicInfo();
        List<String> allergies = archive.allergies() == null
                ? List.of()
                : archive.allergies().stream().map(AllergyItemVO::allergenName).toList();
        List<String> chronics = archive.chronicDiseases() == null
                ? List.of()
                : archive.chronicDiseases().stream().map(ChronicDiseaseVO::diseaseName).toList();
        List<String> families = archive.familyHistories() == null
                ? List.of()
                : archive.familyHistories().stream().map(FamilyHistoryVO::diseaseName).toList();

        return new AiConsultGatewayRequest.ProfileSummary(
                basic.gender(),
                basic.bloodType(),
                basic.heightCm() == null ? "" : basic.heightCm().toPlainString(),
                basic.weightKg() == null ? "" : basic.weightKg().toPlainString(),
                allergies,
                chronics,
                families
        );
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
}
