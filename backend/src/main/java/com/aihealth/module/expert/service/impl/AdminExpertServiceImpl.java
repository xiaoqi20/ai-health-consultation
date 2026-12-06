package com.aihealth.module.expert.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.expert.dto.SaveExpertDTO;
import com.aihealth.module.expert.entity.ExpertProfile;
import com.aihealth.module.expert.enums.ExpertStatus;
import com.aihealth.module.expert.mapper.ExpertProfileMapper;
import com.aihealth.module.expert.service.AdminExpertService;
import com.aihealth.module.expert.vo.AdminExpertVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * 管理端在线专家运营服务实现
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminExpertServiceImpl implements AdminExpertService {

    /** 单个擅长领域标签最大长度 */
    private static final int MAX_TAG_LENGTH = 24;

    /** 默认初始综合评分 */
    private static final BigDecimal DEFAULT_RATING = new BigDecimal("5.00");

    private final ExpertProfileMapper expertProfileMapper;
    private final ObjectMapper objectMapper;

    /**
     * 分页检索在线专家列表，支持关键词、科室、城市与接诊状态筛选
     *
     * @param keyword    可选关键词
     * @param department 可选科室
     * @param city       可选城市
     * @param status     可选接诊状态
     * @param pageNum    页码
     * @param pageSize   每页条数
     * @return 在线专家分页视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public PageVO<AdminExpertVO> pageExperts(
            String keyword,
            String department,
            String city,
            String status,
            int pageNum,
            int pageSize
    ) {
        // 1、规范化分页参数并校验可选接诊状态枚举
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(100, Math.max(1, pageSize));
        ExpertStatus statusEnum = status == null || status.isBlank() ? null : ExpertStatus.fromCode(status);
        String trimmedDepartment = trimToEmpty(department);
        String trimmedCity = trimToEmpty(city);
        String trimmedKeyword = trimToEmpty(keyword);

        // 2、组装动态筛选条件，按最近更新与主键倒序排列
        LambdaQueryWrapper<ExpertProfile> wrapper = new LambdaQueryWrapper<ExpertProfile>()
                .eq(statusEnum != null, ExpertProfile::getStatus, statusEnum == null ? null : statusEnum.name())
                .eq(!trimmedDepartment.isEmpty(), ExpertProfile::getDepartment, trimmedDepartment)
                .eq(!trimmedCity.isEmpty(), ExpertProfile::getCity, trimmedCity);

        if (!trimmedKeyword.isEmpty()) {
            wrapper.and(q -> q.like(ExpertProfile::getName, trimmedKeyword)
                    .or()
                    .like(ExpertProfile::getHospitalName, trimmedKeyword)
                    .or()
                    .like(ExpertProfile::getDepartment, trimmedKeyword)
                    .or()
                    .like(ExpertProfile::getBio, trimmedKeyword));
        }
        wrapper.orderByDesc(ExpertProfile::getUpdatedAt)
                .orderByDesc(ExpertProfile::getId);

        // 3、执行分页查询并转换视图列表
        Page<ExpertProfile> pageResult = expertProfileMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<AdminExpertVO> items = pageResult.getRecords().stream()
                .map(entity -> AdminExpertVO.from(entity, parseSpecialtyTags(entity.getSpecialtyTagsJson())))
                .toList();

        return new PageVO<>(items, pageResult.getTotal(), safePageNum, safePageSize);
    }

    /**
     * 获取指定在线专家详情
     *
     * @param id 专家主键 ID
     * @return 在线专家视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public AdminExpertVO getExpertDetail(Long id) {
        ExpertProfile entity = requireExpert(id);
        return AdminExpertVO.from(entity, parseSpecialtyTags(entity.getSpecialtyTagsJson()));
    }

    /**
     * 新增在线专家资料并校验擅长标签与头像地址
     *
     * @param dto 新增在线专家请求参数
     * @return 新建后的在线专家视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminExpertVO createExpert(SaveExpertDTO dto) {
        // 1、清洗擅长标签、头像地址及接诊状态并序列化标签列表
        List<String> tags = sanitizeTags(dto.getSpecialtyTags());
        String tagsJson = serializeTags(tags);
        String avatarUrl = sanitizeAvatarUrl(dto.getAvatarUrl());
        ExpertStatus targetStatus = dto.getStatus() == null || dto.getStatus().isBlank()
                ? ExpertStatus.ONLINE
                : ExpertStatus.fromCode(dto.getStatus());

        // 2、构造专家实体并落库
        LocalDateTime now = LocalDateTime.now();
        ExpertProfile entity = ExpertProfile.builder()
                .name(dto.getName().trim())
                .avatarUrl(avatarUrl)
                .title(dto.getTitle().trim())
                .department(dto.getDepartment().trim())
                .hospitalName(dto.getHospitalName().trim())
                .province(dto.getProvince().trim())
                .city(dto.getCity().trim())
                .rating(dto.getRating() == null ? DEFAULT_RATING : dto.getRating())
                .consultCount(dto.getConsultCount() == null ? 0 : dto.getConsultCount())
                .specialtyTagsJson(tagsJson)
                .bio(trimToEmpty(dto.getBio()))
                .textConsultPoints(dto.getTextConsultPoints())
                .voiceEnabled(Boolean.TRUE.equals(dto.getVoiceEnabled()) ? 1 : 0)
                .videoEnabled(Boolean.TRUE.equals(dto.getVideoEnabled()) ? 1 : 0)
                .status(targetStatus.name())
                .deleted(0)
                .createdAt(now)
                .updatedAt(now)
                .build();

        expertProfileMapper.insert(entity);
        return AdminExpertVO.from(entity, tags);
    }

    /**
     * 编辑指定在线专家资料
     *
     * @param id  专家主键 ID
     * @param dto 编辑在线专家请求参数
     * @return 更新后的在线专家视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminExpertVO updateExpert(Long id, SaveExpertDTO dto) {
        // 1、确认目标专家存在并校验擅长标签与头像地址
        ExpertProfile existing = requireExpert(id);
        List<String> tags = sanitizeTags(dto.getSpecialtyTags());
        String tagsJson = serializeTags(tags);
        String avatarUrl = sanitizeAvatarUrl(dto.getAvatarUrl());
        String targetStatus = dto.getStatus() == null || dto.getStatus().isBlank()
                ? existing.getStatus()
                : ExpertStatus.fromCode(dto.getStatus()).name();

        // 2、应用基础信息、服务配置与可选评分字段
        existing.setName(dto.getName().trim());
        existing.setAvatarUrl(avatarUrl);
        existing.setTitle(dto.getTitle().trim());
        existing.setDepartment(dto.getDepartment().trim());
        existing.setHospitalName(dto.getHospitalName().trim());
        existing.setProvince(dto.getProvince().trim());
        existing.setCity(dto.getCity().trim());
        if (dto.getRating() != null) {
            existing.setRating(dto.getRating());
        }
        if (dto.getConsultCount() != null) {
            existing.setConsultCount(dto.getConsultCount());
        }
        existing.setSpecialtyTagsJson(tagsJson);
        existing.setBio(trimToEmpty(dto.getBio()));
        existing.setTextConsultPoints(dto.getTextConsultPoints());
        existing.setVoiceEnabled(Boolean.TRUE.equals(dto.getVoiceEnabled()) ? 1 : 0);
        existing.setVideoEnabled(Boolean.TRUE.equals(dto.getVideoEnabled()) ? 1 : 0);
        existing.setStatus(targetStatus);
        existing.setUpdatedAt(LocalDateTime.now());

        expertProfileMapper.updateById(existing);
        return AdminExpertVO.from(existing, tags);
    }

    /**
     * 切换指定在线专家的接诊状态
     *
     * @param id     专家主键 ID
     * @param status 目标接诊状态
     * @return 更新后的在线专家视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminExpertVO updateExpertStatus(Long id, String status) {
        ExpertProfile existing = requireExpert(id);
        ExpertStatus targetStatus = ExpertStatus.fromCode(status);

        existing.setStatus(targetStatus.name());
        existing.setUpdatedAt(LocalDateTime.now());
        expertProfileMapper.updateById(existing);
        return AdminExpertVO.from(existing, parseSpecialtyTags(existing.getSpecialtyTagsJson()));
    }

    /**
     * 逻辑删除指定在线专家资料
     *
     * @param id 专家主键 ID
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteExpert(Long id) {
        requireExpert(id);
        expertProfileMapper.deleteById(id);
    }

    /**
     * 校验专家主键是否存在且未删除
     *
     * @param id 专家主键 ID
     * @return 在线专家实体
     * @author xiaoqi
     * @date 2026-12-06
     */
    private ExpertProfile requireExpert(Long id) {
        ExpertProfile entity = expertProfileMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "未找到对应的在线专家记录");
        }
        return entity;
    }

    /**
     * 清洗并去重擅长领域标签列表
     *
     * @param rawTags 原始标签集合
     * @return 清洗去重后的有效标签列表
     * @author xiaoqi
     * @date 2026-12-06
     */
    private List<String> sanitizeTags(List<String> rawTags) {
        if (rawTags == null || rawTags.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请至少填写 1 个擅长领域标签");
        }
        Set<String> deduplicated = new LinkedHashSet<>();
        for (String tag : rawTags) {
            if (tag == null) {
                continue;
            }
            String trimmed = tag.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (trimmed.length() > MAX_TAG_LENGTH) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "单个擅长标签长度不能超过 " + MAX_TAG_LENGTH + " 个字符");
            }
            deduplicated.add(trimmed);
        }
        if (deduplicated.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请至少填写 1 个有效的擅长领域标签");
        }
        if (deduplicated.size() > 10) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "擅长领域标签最多 10 个");
        }
        return new ArrayList<>(deduplicated);
    }

    /**
     * 校验并规范化专家头像地址，仅放行绝对网络路径或站内相对路径
     *
     * @param rawAvatarUrl 原始头像地址
     * @return 清洗后的头像地址
     * @author xiaoqi
     * @date 2026-12-06
     */
    private String sanitizeAvatarUrl(String rawAvatarUrl) {
        String trimmed = trimToEmpty(rawAvatarUrl);
        if (trimmed.isEmpty()) {
            return "";
        }
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://") && !trimmed.startsWith("/")) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "头像地址必须以 http://、https:// 或 / 开头");
        }
        return trimmed;
    }

    /**
     * 将擅长标签列表序列化为 JSON 数组文本
     *
     * @param tags 有效擅长标签列表
     * @return JSON 数组字符串
     * @author xiaoqi
     * @date 2026-12-06
     */
    private String serializeTags(List<String> tags) {
        try {
            return objectMapper.writeValueAsString(tags);
        } catch (JacksonException ex) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "擅长领域标签序列化失败");
        }
    }

    /**
     * 反序列化擅长领域标签 JSON 文本
     *
     * @param json 标签数组文本
     * @return 标签列表
     * @author xiaoqi
     * @date 2026-12-06
     */
    private List<String> parseSpecialtyTags(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> parsed = objectMapper.readValue(json, new TypeReference<>() {
            });
            return parsed == null ? List.of() : parsed.stream()
                    .filter(Objects::nonNull)
                    .map(String::trim)
                    .filter(item -> !item.isEmpty())
                    .toList();
        } catch (Exception ex) {
            log.warn("解析专家擅长领域标签失败: {}", ex.getMessage());
            return List.of();
        }
    }

    /**
     * 将空字符串或空白文本统一裁剪为空串
     *
     * @param text 原始文本
     * @return 裁剪后的字符串
     * @author xiaoqi
     * @date 2026-12-06
     */
    private String trimToEmpty(String text) {
        return text == null ? "" : text.trim();
    }
}
