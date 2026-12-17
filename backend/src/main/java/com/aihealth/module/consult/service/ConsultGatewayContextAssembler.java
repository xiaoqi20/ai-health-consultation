package com.aihealth.module.consult.service;

import com.aihealth.module.consult.client.AiConsultGatewayRequest;
import com.aihealth.module.consult.entity.ConsultMessage;
import com.aihealth.module.consult.enums.ConsultSessionType;
import com.aihealth.module.consult.mapper.ConsultMessageMapper;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * AI 问诊网关上下文组装：统一归属校验、档案授权摘要、资料附件上下文与历史摘要
 *
 * @author xiaoqi
 * @date 2026-12-16
 */
@Component
public class ConsultGatewayContextAssembler {

    private final HealthProfileService healthProfileService;
    private final HealthLibraryService healthLibraryService;
    private final ConsultMessageMapper consultMessageMapper;

    public ConsultGatewayContextAssembler(
            HealthProfileService healthProfileService,
            HealthLibraryService healthLibraryService,
            ConsultMessageMapper consultMessageMapper
    ) {
        this.healthProfileService = healthProfileService;
        this.healthLibraryService = healthLibraryService;
        this.consultMessageMapper = consultMessageMapper;
    }

    /**
     * 预检上下文：已归属的资料附件、解析后的会话模式与已授权档案摘要
     *
     * @param ownedDocs     已校验归属的健康资料
     * @param ownedFiles    已校验归属的临时附件
     * @param sessionType   解析后的会话模式
     * @param profileSummary 已授权档案摘要（未授权时为 null）
     * @author xiaoqi
     * @date 2026-12-16
     */
    public record Preflight(
            List<HealthDocVO> ownedDocs,
            List<HealthFileVO> ownedFiles,
            ConsultSessionType sessionType,
            AiConsultGatewayRequest.ProfileSummary profileSummary
    ) {
    }

    /**
     * 校验本次关联资料与附件归属权，并解析会话模式和档案授权摘要
     *
     * @param currentUserId  当前登录用户 ID
     * @param rawSessionType 客户端传入的会话模式
     * @param docIds         关联健康资料 ID
     * @param fileIds        关联临时附件 ID
     * @return 预检上下文
     * @author xiaoqi
     * @date 2026-12-16
     */
    public Preflight preflight(
            Long currentUserId,
            String rawSessionType,
            List<Long> docIds,
            List<Long> fileIds
    ) {
        List<HealthDocVO> ownedDocs = healthLibraryService.listOwnedDocsByIds(currentUserId, docIds);
        List<HealthFileVO> ownedFiles = healthLibraryService.listOwnedConsultFilesByIds(currentUserId, fileIds);
        ConsultSessionType sessionType = ConsultSessionType.resolveOrDefault(rawSessionType);
        if (sessionType == ConsultSessionType.GENERAL_QA && (!ownedDocs.isEmpty() || !ownedFiles.isEmpty())) {
            sessionType = ConsultSessionType.RECORD_ANALYSIS;
        }
        HealthArchiveVO archive = healthProfileService.getHealthArchive(currentUserId);
        return new Preflight(ownedDocs, ownedFiles, sessionType, toProfileSummaryIfAuthorized(archive));
    }

    /**
     * 构建指向 ai-service 的网关请求（含受控资料与附件上下文）
     *
     * @param currentUserId  当前登录用户 ID
     * @param preflight      预检上下文
     * @param question       提问正文
     * @param history        最近多轮历史摘要
     * @param docIds         关联健康资料 ID
     * @param fileIds        关联临时附件 ID
     * @return 内部网关请求
     * @author xiaoqi
     * @date 2026-12-16
     */
    public AiConsultGatewayRequest buildRequest(
            Long currentUserId,
            Preflight preflight,
            String question,
            List<AiConsultGatewayRequest.HistoryItem> history,
            List<Long> docIds,
            List<Long> fileIds
    ) {
        List<AiConsultGatewayRequest.DocContext> docContexts =
                buildDocContexts(currentUserId, docIds, preflight.ownedDocs());
        List<AiConsultGatewayRequest.FileContext> fileContexts =
                buildFileContexts(currentUserId, fileIds, preflight.ownedFiles());
        return new AiConsultGatewayRequest(
                currentUserId,
                preflight.sessionType().name(),
                question,
                history,
                preflight.profileSummary(),
                docContexts,
                fileContexts
        );
    }

    /**
     * 加载指定消息之前的最近多轮历史摘要（重试时不重复放入当前提问）
     *
     * @param sessionId      会话 ID
     * @param currentUserId  当前登录用户 ID
     * @param beforeMessageId 仅加载该消息 ID 之前的历史（为空时取最近六条）
     * @return 按时间升序的历史摘要
     * @author xiaoqi
     * @date 2026-12-16
     */
    public List<AiConsultGatewayRequest.HistoryItem> loadHistoryBefore(
            Long sessionId,
            Long currentUserId,
            Long beforeMessageId
    ) {
        LambdaQueryWrapper<ConsultMessage> wrapper = new LambdaQueryWrapper<ConsultMessage>()
                .eq(ConsultMessage::getSessionId, sessionId)
                .eq(ConsultMessage::getUserId, currentUserId)
                .orderByDesc(ConsultMessage::getId)
                .last("LIMIT 6");
        if (beforeMessageId != null) {
            wrapper.lt(ConsultMessage::getId, beforeMessageId);
        }
        List<ConsultMessage> recent = consultMessageMapper.selectList(wrapper);
        if (recent.isEmpty()) {
            return List.of();
        }
        List<ConsultMessage> chronological = new ArrayList<>(recent);
        Collections.reverse(chronological);
        return chronological.stream()
                .map(m -> new AiConsultGatewayRequest.HistoryItem(m.getRole(), abbreviate(m.getContent(), 300)))
                .toList();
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

    private AiConsultGatewayRequest.ProfileSummary toProfileSummaryIfAuthorized(HealthArchiveVO archive) {
        if (archive == null || archive.basicInfo() == null || !archive.basicInfo().aiReadAuthorized()) {
            return null;
        }
        BasicInfoVO basic = archive.basicInfo();
        AiConsultGatewayRequest.ProfileSummary summary = new AiConsultGatewayRequest.ProfileSummary(
                normalizeProfileMarker(basic.gender()),
                normalizeProfileMarker(basic.bloodType()),
                basic.heightCm() == null ? "" : basic.heightCm().toPlainString(),
                basic.weightKg() == null ? "" : basic.weightKg().toPlainString(),
                normalizeProfileItems(archive.allergies() == null ? null
                        : archive.allergies().stream().map(AllergyItemVO::allergenName).toList()),
                normalizeProfileItems(archive.chronicDiseases() == null ? null
                        : archive.chronicDiseases().stream().map(ChronicDiseaseVO::diseaseName).toList()),
                normalizeProfileItems(archive.familyHistories() == null ? null
                        : archive.familyHistories().stream().map(FamilyHistoryVO::diseaseName).toList())
        );
        return summary.hasMeaningfulContent() ? summary : null;
    }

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

    private String abbreviate(String text, int maxLen) {
        if (text == null) {
            return "";
        }
        return text.length() <= maxLen ? text : text.substring(0, maxLen) + "...";
    }
}
