package com.aihealth.module.consult.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.consult.client.AiVoiceGatewayClient;
import com.aihealth.module.consult.client.AiVoiceGatewayClient.HotwordPayload;
import com.aihealth.module.consult.client.AiVoiceGatewayClient.HotwordSyncResponse;
import com.aihealth.module.consult.dto.ImportVoiceHotwordDTO;
import com.aihealth.module.consult.dto.SaveVoiceHotwordDTO;
import com.aihealth.module.consult.entity.AiVoiceHotword;
import com.aihealth.module.consult.enums.VoiceHotwordCategory;
import com.aihealth.module.consult.enums.VoiceHotwordStatus;
import com.aihealth.module.consult.mapper.AiVoiceHotwordMapper;
import com.aihealth.module.consult.service.AdminVoiceHotwordService;
import com.aihealth.module.consult.service.VoiceHotwordStateStore;
import com.aihealth.module.consult.vo.AdminVoiceHotwordVO;
import com.aihealth.module.consult.vo.VoiceHotwordImportVO;
import com.aihealth.module.consult.vo.VoiceHotwordSyncStateVO;
import com.aihealth.module.consult.vo.VoiceHotwordSyncVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * 管理端语音医疗热词管理业务实现（负责热词维护、批量导入与双层热更新推送）
 *
 * @author xiaoqi
 * @date 2026-12-18
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminVoiceHotwordServiceImpl implements AdminVoiceHotwordService {

    /** 默认云端热词权重 */
    private static final int DEFAULT_WEIGHT = 4;

    /** 标准医学术语最大长度 */
    private static final int MAX_TERM_LENGTH = 64;

    /** 单个误识变体最大长度 */
    private static final int MAX_ALIAS_LENGTH = 64;

    /** 单个术语最多维护的误识变体数量 */
    private static final int MAX_ALIAS_COUNT = 30;

    private final AiVoiceHotwordMapper hotwordMapper;
    private final AiVoiceGatewayClient voiceGatewayClient;
    private final VoiceHotwordStateStore stateStore;
    private final ObjectMapper objectMapper;

    /**
     * 分页查询语音医疗热词列表，支持关键词、分类与启停状态筛选
     *
     * @param keyword  可选关键词（匹配标准术语或误识变体）
     * @param category 可选医学分类编码
     * @param status   可选启停状态编码
     * @param pageNum  当前页码
     * @param pageSize 每页条数
     * @return 热词分页结果
     * @author xiaoqi
     * @date 2026-12-18
     */
    @Override
    public PageVO<AdminVoiceHotwordVO> pageHotwords(
            String keyword,
            String category,
            String status,
            int pageNum,
            int pageSize
    ) {
        // 1、规范化分页参数并校验可选筛选枚举
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(100, Math.max(1, pageSize));
        String validCategory = (category != null && !category.isBlank())
                ? VoiceHotwordCategory.fromCodeOrThrow(category).getCode()
                : null;
        String validStatus = (status != null && !status.isBlank())
                ? VoiceHotwordStatus.fromCodeOrThrow(status).getCode()
                : null;
        String trimmedKeyword = keyword == null ? "" : keyword.trim();

        // 2、组装筛选条件，按最近更新与主键倒序排列
        LambdaQueryWrapper<AiVoiceHotword> wrapper = new LambdaQueryWrapper<AiVoiceHotword>()
                .eq(validCategory != null, AiVoiceHotword::getCategory, validCategory)
                .eq(validStatus != null, AiVoiceHotword::getStatus, validStatus);
        if (!trimmedKeyword.isEmpty()) {
            wrapper.and(query -> query.like(AiVoiceHotword::getTerm, trimmedKeyword)
                    .or()
                    .like(AiVoiceHotword::getAliasesJson, trimmedKeyword));
        }
        wrapper.orderByDesc(AiVoiceHotword::getUpdatedAt)
                .orderByDesc(AiVoiceHotword::getId);

        // 3、执行分页查询并转换视图列表
        Page<AiVoiceHotword> pageResult = hotwordMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<AdminVoiceHotwordVO> items = pageResult.getRecords().stream()
                .map(entity -> AdminVoiceHotwordVO.from(entity, parseAliases(entity.getAliasesJson())))
                .toList();
        return new PageVO<>(items, pageResult.getTotal(), safePageNum, safePageSize);
    }

    /**
     * 新增语音医疗热词并刷新内存纠错词典
     *
     * @param adminId 当前管理员 ID
     * @param dto     新增热词参数载荷
     * @return 新建后的热词视图
     * @author xiaoqi
     * @date 2026-12-18
     */
    @Override
    public AdminVoiceHotwordVO createHotword(Long adminId, SaveVoiceHotwordDTO dto) {
        // 1、规范化并校验术语、分类、权重、状态与误识变体
        String term = normalizeTerm(dto.getTerm());
        VoiceHotwordCategory category = VoiceHotwordCategory.fromCodeOrThrow(dto.getCategory());
        VoiceHotwordStatus status = VoiceHotwordStatus.fromCodeOrDefault(dto.getStatus(), VoiceHotwordStatus.ENABLED);
        int weight = normalizeWeight(dto.getWeight());
        List<String> aliases = normalizeAliases(dto.getAliases(), term);

        // 2、校验标准术语唯一性
        Long duplicateCount = hotwordMapper.selectCount(
                new LambdaQueryWrapper<AiVoiceHotword>().eq(AiVoiceHotword::getTerm, term)
        );
        if (duplicateCount != null && duplicateCount > 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "标准医学术语已存在：" + term);
        }

        // 3、写入数据库并推送最新纠错词典
        LocalDateTime now = LocalDateTime.now();
        AiVoiceHotword entity = AiVoiceHotword.builder()
                .term(term)
                .aliasesJson(serializeAliases(aliases))
                .category(category.getCode())
                .weight(weight)
                .status(status.getCode())
                .updatedBy(adminId)
                .createdAt(now)
                .updatedAt(now)
                .build();
        try {
            hotwordMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "标准医学术语已存在：" + term);
        }
        refreshCorrectionDictionary();
        return AdminVoiceHotwordVO.from(entity, aliases);
    }

    /**
     * 编辑指定语音医疗热词并刷新内存纠错词典
     *
     * @param adminId 当前管理员 ID
     * @param id      热词主键 ID
     * @param dto     编辑热词参数载荷
     * @return 更新后的热词视图
     * @author xiaoqi
     * @date 2026-12-18
     */
    @Override
    public AdminVoiceHotwordVO updateHotword(Long adminId, Long id, SaveVoiceHotwordDTO dto) {
        // 1、确认目标热词存在并规范化参数
        AiVoiceHotword existing = requireHotword(id);
        String term = normalizeTerm(dto.getTerm());
        VoiceHotwordCategory category = VoiceHotwordCategory.fromCodeOrThrow(dto.getCategory());
        VoiceHotwordStatus status = VoiceHotwordStatus.fromCodeOrDefault(
                dto.getStatus(),
                VoiceHotwordStatus.fromCodeOrThrow(existing.getStatus())
        );
        int weight = normalizeWeight(dto.getWeight());
        List<String> aliases = normalizeAliases(dto.getAliases(), term);

        // 2、术语发生变更时校验唯一性
        if (!existing.getTerm().equals(term)) {
            Long duplicateCount = hotwordMapper.selectCount(
                    new LambdaQueryWrapper<AiVoiceHotword>()
                            .eq(AiVoiceHotword::getTerm, term)
                            .ne(AiVoiceHotword::getId, id)
            );
            if (duplicateCount != null && duplicateCount > 0) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "标准医学术语已存在：" + term);
            }
        }

        // 3、更新数据库并推送最新纠错词典
        existing.setTerm(term);
        existing.setAliasesJson(serializeAliases(aliases));
        existing.setCategory(category.getCode());
        existing.setWeight(weight);
        existing.setStatus(status.getCode());
        existing.setUpdatedBy(adminId);
        existing.setUpdatedAt(LocalDateTime.now());
        try {
            hotwordMapper.updateById(existing);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "标准医学术语已存在：" + term);
        }
        refreshCorrectionDictionary();
        return AdminVoiceHotwordVO.from(existing, aliases);
    }

    /**
     * 切换指定语音医疗热词启停状态并刷新内存纠错词典
     *
     * @param adminId 当前管理员 ID
     * @param id      热词主键 ID
     * @param status  目标启停状态编码
     * @return 更新后的热词视图
     * @author xiaoqi
     * @date 2026-12-18
     */
    @Override
    public AdminVoiceHotwordVO updateStatus(Long adminId, Long id, String status) {
        AiVoiceHotword existing = requireHotword(id);
        VoiceHotwordStatus targetStatus = VoiceHotwordStatus.fromCodeOrThrow(status);
        existing.setStatus(targetStatus.getCode());
        existing.setUpdatedBy(adminId);
        existing.setUpdatedAt(LocalDateTime.now());
        hotwordMapper.updateById(existing);
        refreshCorrectionDictionary();
        return AdminVoiceHotwordVO.from(existing, parseAliases(existing.getAliasesJson()));
    }

    /**
     * 删除指定语音医疗热词并刷新内存纠错词典
     *
     * @param id 热词主键 ID
     * @author xiaoqi
     * @date 2026-12-18
     */
    @Override
    public void deleteHotword(Long id) {
        requireHotword(id);
        hotwordMapper.deleteById(id);
        refreshCorrectionDictionary();
    }

    /**
     * 批量导入语音医疗热词（按标准术语存在则更新、不存在则新增）
     *
     * @param adminId 当前管理员 ID
     * @param dto     批量导入参数载荷
     * @return 导入结果统计
     * @author xiaoqi
     * @date 2026-12-18
     */
    @Override
    public VoiceHotwordImportVO importHotwords(Long adminId, ImportVoiceHotwordDTO dto) {
        int created = 0;
        int updated = 0;
        LocalDateTime now = LocalDateTime.now();

        for (SaveVoiceHotwordDTO item : dto.getItems()) {
            if (item == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "批量导入条目不能为空");
            }
            String term = normalizeTerm(item.getTerm());
            VoiceHotwordCategory category = VoiceHotwordCategory.fromCodeOrThrow(item.getCategory());
            VoiceHotwordStatus status = VoiceHotwordStatus.fromCodeOrDefault(item.getStatus(), VoiceHotwordStatus.ENABLED);
            int weight = normalizeWeight(item.getWeight());
            List<String> aliases = normalizeAliases(item.getAliases(), term);
            String aliasesJson = serializeAliases(aliases);

            AiVoiceHotword existing = hotwordMapper.selectOne(
                    new LambdaQueryWrapper<AiVoiceHotword>().eq(AiVoiceHotword::getTerm, term)
            );
            if (existing == null) {
                AiVoiceHotword entity = AiVoiceHotword.builder()
                        .term(term)
                        .aliasesJson(aliasesJson)
                        .category(category.getCode())
                        .weight(weight)
                        .status(status.getCode())
                        .updatedBy(adminId)
                        .createdAt(now)
                        .updatedAt(now)
                        .build();
                try {
                    hotwordMapper.insert(entity);
                    created++;
                } catch (DuplicateKeyException ex) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "批量导入存在重复的标准医学术语：" + term);
                }
            } else {
                existing.setAliasesJson(aliasesJson);
                existing.setCategory(category.getCode());
                existing.setWeight(weight);
                existing.setStatus(status.getCode());
                existing.setUpdatedBy(adminId);
                existing.setUpdatedAt(now);
                hotwordMapper.updateById(existing);
                updated++;
            }
        }
        refreshCorrectionDictionary();
        return new VoiceHotwordImportVO(created, updated, created + updated);
    }

    /**
     * 将当前已启用热词同步至百炼云端热词表并持久化云端热词表标识
     *
     * @return 云端热词表同步结果
     * @author xiaoqi
     * @date 2026-12-18
     */
    @Override
    public VoiceHotwordSyncVO syncCloudVocabulary() {
        List<AiVoiceHotword> enabled = listEnabledHotwords();
        List<HotwordPayload> payloads = toPayloads(enabled);
        try {
            HotwordSyncResponse remote = voiceGatewayClient.syncHotwords(payloads, stateStore.getVocabularyId());
            boolean synced = Boolean.TRUE.equals(remote.synced());
            boolean degraded = Boolean.TRUE.equals(remote.degraded()) || !synced;
            String vocabularyId = remote.vocabularyId();
            String lastSyncAt = stateStore.getLastSyncAt();
            if (synced && vocabularyId != null && !vocabularyId.isBlank()) {
                lastSyncAt = DateTimeUtil.formatDateTime(LocalDateTime.now());
                stateStore.saveSyncState(vocabularyId, lastSyncAt);
            }
            String effectiveVocabularyId = (vocabularyId != null && !vocabularyId.isBlank())
                    ? vocabularyId
                    : emptyToNull(stateStore.getVocabularyId());
            int count = remote.count() == null ? payloads.size() : remote.count();
            String provider = remote.provider() == null ? "unknown" : remote.provider();
            String message = remote.message() == null ? "" : remote.message();
            return new VoiceHotwordSyncVO(
                    synced,
                    effectiveVocabularyId,
                    provider,
                    message,
                    count,
                    degraded,
                    emptyToNull(lastSyncAt),
                    enabled.size()
            );
        } catch (Exception ex) {
            log.warn("调用语音热词云端同步服务失败，errType={}", ex.getClass().getSimpleName());
            return new VoiceHotwordSyncVO(
                    false,
                    emptyToNull(stateStore.getVocabularyId()),
                    "unavailable",
                    "语音热词同步服务暂不可用，请确认 AI 服务已启动后重试",
                    payloads.size(),
                    true,
                    emptyToNull(stateStore.getLastSyncAt()),
                    enabled.size()
            );
        }
    }

    /**
     * 查询当前云端热词表同步状态
     *
     * @return 云端同步状态视图
     * @author xiaoqi
     * @date 2026-12-18
     */
    @Override
    public VoiceHotwordSyncStateVO getSyncState() {
        long enabledCount = 0L;
        Long count = hotwordMapper.selectCount(
                new LambdaQueryWrapper<AiVoiceHotword>().eq(AiVoiceHotword::getStatus, VoiceHotwordStatus.ENABLED.getCode())
        );
        if (count != null) {
            enabledCount = count;
        }
        return new VoiceHotwordSyncStateVO(
                emptyToNull(stateStore.getVocabularyId()),
                emptyToNull(stateStore.getLastSyncAt()),
                enabledCount
        );
    }

    /**
     * 推送当前已启用热词全量刷新 ai-service 内存纠错词典（失败时记录告警不阻断主流程）
     *
     * @author xiaoqi
     * @date 2026-12-18
     */
    @Override
    public void refreshCorrectionDictionary() {
        try {
            List<HotwordPayload> payloads = toPayloads(listEnabledHotwords());
            voiceGatewayClient.reloadHotwords(payloads, stateStore.getVocabularyId());
        } catch (Exception ex) {
            log.warn("刷新语音热词纠错词典失败，将在下次热词变更或服务重启时重试，原因={}", ex.getMessage());
        }
    }

    /**
     * 查询全部已启用热词并按权重与编号排序
     *
     * @return 已启用热词实体列表
     * @author xiaoqi
     * @date 2026-12-18
     */
    private List<AiVoiceHotword> listEnabledHotwords() {
        return hotwordMapper.selectList(
                new LambdaQueryWrapper<AiVoiceHotword>()
                        .eq(AiVoiceHotword::getStatus, VoiceHotwordStatus.ENABLED.getCode())
                        .orderByDesc(AiVoiceHotword::getWeight)
                        .orderByAsc(AiVoiceHotword::getId)
        );
    }

    /**
     * 将热词实体列表转换为内部传输条目列表
     *
     * @param entities 热词实体列表
     * @return 内部传输条目列表
     * @author xiaoqi
     * @date 2026-12-18
     */
    private List<HotwordPayload> toPayloads(List<AiVoiceHotword> entities) {
        List<HotwordPayload> payloads = new ArrayList<>();
        for (AiVoiceHotword entity : entities) {
            payloads.add(new HotwordPayload(
                    entity.getTerm(),
                    parseAliases(entity.getAliasesJson()),
                    entity.getCategory(),
                    normalizeWeight(entity.getWeight())
            ));
        }
        return payloads;
    }

    /**
     * 按主键查询热词，不存在时抛出参数异常
     *
     * @param id 热词主键 ID
     * @return 热词实体
     * @author xiaoqi
     * @date 2026-12-18
     */
    private AiVoiceHotword requireHotword(Long id) {
        AiVoiceHotword entity = hotwordMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "语音热词不存在或已被删除");
        }
        return entity;
    }

    /**
     * 规范化标准医学术语文本
     *
     * @param rawTerm 原始术语文本
     * @return 去除首尾空白后的术语文本
     * @author xiaoqi
     * @date 2026-12-18
     */
    private String normalizeTerm(String rawTerm) {
        String term = rawTerm == null ? "" : rawTerm.trim();
        if (term.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "标准医学术语不能为空");
        }
        if (term.length() > MAX_TERM_LENGTH) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "标准医学术语长度不能超过 64 个字符");
        }
        return term;
    }

    /**
     * 规范化云端热词权重，缺省时使用默认权重
     *
     * @param weight 原始权重
     * @return 归一化后的权重（1~5）
     * @author xiaoqi
     * @date 2026-12-18
     */
    private int normalizeWeight(Integer weight) {
        if (weight == null) {
            return DEFAULT_WEIGHT;
        }
        if (weight < 1 || weight > 5) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "热词权重必须在 1 到 5 之间");
        }
        return weight;
    }

    /**
     * 规范化常见误识变体列表（去空白、去重并过滤与标准术语相同的项）
     *
     * @param aliases 原始变体列表
     * @param term    标准医学术语
     * @return 规范化后的变体列表
     * @author xiaoqi
     * @date 2026-12-18
     */
    private List<String> normalizeAliases(List<String> aliases, String term) {
        if (aliases == null || aliases.isEmpty()) {
            return List.of();
        }
        Set<String> unique = new LinkedHashSet<>();
        for (String raw : aliases) {
            if (raw == null) {
                continue;
            }
            String alias = raw.trim();
            if (alias.isEmpty() || alias.equals(term)) {
                continue;
            }
            if (alias.length() > MAX_ALIAS_LENGTH) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "误识变体长度不能超过 64 个字符");
            }
            if (!unique.contains(alias) && unique.size() >= MAX_ALIAS_COUNT) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "单个标准术语最多维护 30 个误识变体");
            }
            unique.add(alias);
        }
        return List.copyOf(unique);
    }

    /**
     * 序列化误识变体列表为 JSON 数组文本
     *
     * @param aliases 规范化后的变体列表
     * @return JSON 数组文本
     * @author xiaoqi
     * @date 2026-12-18
     */
    private String serializeAliases(List<String> aliases) {
        try {
            return objectMapper.writeValueAsString(aliases == null ? List.of() : aliases);
        } catch (Exception ex) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "误识变体列表序列化失败");
        }
    }

    /**
     * 反序列化误识变体 JSON 数组文本
     *
     * @param json 变体数组文本
     * @return 变体列表，解析失败时返回空列表
     * @author xiaoqi
     * @date 2026-12-18
     */
    private List<String> parseAliases(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> parsed = objectMapper.readValue(json, new TypeReference<>() {
            });
            if (parsed == null) {
                return List.of();
            }
            return parsed.stream()
                    .filter(item -> item != null && !item.isBlank())
                    .map(String::trim)
                    .toList();
        } catch (Exception ex) {
            log.warn("解析语音热词误识变体列表失败: {}", ex.getMessage());
            return List.of();
        }
    }

    /**
     * 空白字符串转为 null，便于前端区分未同步状态
     *
     * @param value 原始字符串
     * @return 非空白时返回原值，否则返回 null
     * @author xiaoqi
     * @date 2026-12-18
     */
    private String emptyToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
