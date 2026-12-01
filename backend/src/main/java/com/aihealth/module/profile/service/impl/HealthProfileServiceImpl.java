package com.aihealth.module.profile.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.module.profile.dto.CreateAllergyDTO;
import com.aihealth.module.profile.dto.SaveChronicDiseaseDTO;
import com.aihealth.module.profile.dto.SaveFamilyHistoryDTO;
import com.aihealth.module.profile.dto.UpdateBasicInfoDTO;
import com.aihealth.module.profile.entity.HealthAllergy;
import com.aihealth.module.profile.entity.HealthChronicDisease;
import com.aihealth.module.profile.entity.HealthFamilyHistory;
import com.aihealth.module.profile.entity.HealthProfile;
import com.aihealth.module.profile.mapper.HealthAllergyMapper;
import com.aihealth.module.profile.mapper.HealthChronicDiseaseMapper;
import com.aihealth.module.profile.mapper.HealthFamilyHistoryMapper;
import com.aihealth.module.profile.mapper.HealthProfileMapper;
import com.aihealth.module.profile.service.HealthProfileService;
import com.aihealth.module.profile.vo.AllergyItemVO;
import com.aihealth.module.profile.vo.BasicInfoVO;
import com.aihealth.module.profile.vo.ChronicDiseaseVO;
import com.aihealth.module.profile.vo.FamilyHistoryVO;
import com.aihealth.module.profile.vo.HealthArchiveVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.time.Year;
import java.util.List;
import java.util.Objects;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * 患者个人健康档案核心业务逻辑实现类
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Service
public class HealthProfileServiceImpl implements HealthProfileService {

    private final HealthProfileMapper healthProfileMapper;
    private final HealthAllergyMapper healthAllergyMapper;
    private final HealthChronicDiseaseMapper healthChronicDiseaseMapper;
    private final HealthFamilyHistoryMapper healthFamilyHistoryMapper;

    public HealthProfileServiceImpl(
            HealthProfileMapper healthProfileMapper,
            HealthAllergyMapper healthAllergyMapper,
            HealthChronicDiseaseMapper healthChronicDiseaseMapper,
            HealthFamilyHistoryMapper healthFamilyHistoryMapper
    ) {
        this.healthProfileMapper = healthProfileMapper;
        this.healthAllergyMapper = healthAllergyMapper;
        this.healthChronicDiseaseMapper = healthChronicDiseaseMapper;
        this.healthFamilyHistoryMapper = healthFamilyHistoryMapper;
    }

    /**
     * 获取当前登录用户的完整健康档案（没有填过数据时返回空态，不自动塞入假数据）
     *
     * @param userId 当前登录患者用户 ID
     * @return 完整健康档案视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public HealthArchiveVO getHealthArchive(Long userId) {
        // 1、查询本人基础档案信息，没有建档时返回干净的默认空对象（aiReadAuthorized 默认开启）
        HealthProfile profile = findProfileByUserId(userId);
        BasicInfoVO basicInfo = profile == null
                ? new BasicInfoVO("", "UNKNOWN", "UNKNOWN", null, null, true)
                : toBasicInfoVO(profile);

        // 2、按顺序查询本人名下的过敏史标签列表
        List<AllergyItemVO> allergies = healthAllergyMapper.selectList(
                        new LambdaQueryWrapper<HealthAllergy>()
                                .eq(HealthAllergy::getUserId, userId)
                                .orderByAsc(HealthAllergy::getId)
                ).stream()
                .map(item -> new AllergyItemVO(item.getId(), item.getAllergenName()))
                .toList();

        // 3、按确诊年份倒序查询本人名下的慢性病史列表
        List<ChronicDiseaseVO> chronicDiseases = healthChronicDiseaseMapper.selectList(
                        new LambdaQueryWrapper<HealthChronicDisease>()
                                .eq(HealthChronicDisease::getUserId, userId)
                                .orderByDesc(HealthChronicDisease::getDiagnosedYear, HealthChronicDisease::getId)
                ).stream()
                .map(this::toChronicDiseaseVO)
                .toList();

        // 4、查询本人录入的家族病史列表（仅本人账户可见，不做跨账户共享）
        List<FamilyHistoryVO> familyHistories = healthFamilyHistoryMapper.selectList(
                        new LambdaQueryWrapper<HealthFamilyHistory>()
                                .eq(HealthFamilyHistory::getUserId, userId)
                                .orderByDesc(HealthFamilyHistory::getId)
                ).stream()
                .map(this::toFamilyHistoryVO)
                .toList();

        return new HealthArchiveVO(basicInfo, allergies, chronicDiseases, familyHistories);
    }

    /**
     * 增量更新健康档案基本信息或 AI 读取授权开关
     *
     * @param userId 当前登录患者用户 ID
     * @param dto 基本信息更新入参
     * @return 更新后的基本信息视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public BasicInfoVO updateBasicInfo(Long userId, UpdateBasicInfoDTO dto) {
        // 1、检查是否至少传入了一个有效字段，防止全空提交
        if (dto.getRealName() == null
                && dto.getGender() == null
                && dto.getBloodType() == null
                && dto.getHeightCm() == null
                && dto.getWeightKg() == null
                && dto.getAiReadAuthorized() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请至少填写一项需要更新的基本信息");
        }

        // 2、如果前端传了姓名，去掉首尾空格后不能是空字符串
        String trimmedName = null;
        if (dto.getRealName() != null) {
            trimmedName = dto.getRealName().trim();
            if (trimmedName.isEmpty()) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "姓名不能为空");
            }
        }

        // 3、查出已有档案，如果没有就自动新建一条初始化空记录
        HealthProfile profile = findProfileByUserId(userId);
        boolean isNew = false;
        if (profile == null) {
            isNew = true;
            profile = new HealthProfile();
            profile.setUserId(userId);
            profile.setRealName("");
            profile.setGender("UNKNOWN");
            profile.setBloodType("UNKNOWN");
            profile.setAiReadAuthorized(1);
        }

        // 4、只覆盖本次前端传过来的字段，未传的字段保持原值不变
        if (trimmedName != null) {
            profile.setRealName(trimmedName);
        }
        if (dto.getGender() != null) {
            profile.setGender(dto.getGender());
        }
        if (dto.getBloodType() != null) {
            profile.setBloodType(dto.getBloodType());
        }
        if (dto.getHeightCm() != null) {
            profile.setHeightCm(dto.getHeightCm());
        }
        if (dto.getWeightKg() != null) {
            profile.setWeightKg(dto.getWeightKg());
        }
        if (dto.getAiReadAuthorized() != null) {
            profile.setAiReadAuthorized(Boolean.TRUE.equals(dto.getAiReadAuthorized()) ? 1 : 0);
        }

        // 5、写回数据库并返回最新视图
        if (isNew) {
            healthProfileMapper.insert(profile);
        } else {
            healthProfileMapper.updateById(profile);
        }
        return toBasicInfoVO(profile);
    }

    /**
     * 新增过敏史标签（同一患者不可重复添加相同过敏原）
     *
     * @param userId 当前登录患者用户 ID
     * @param dto 新增过敏史入参
     * @return 新增后的过敏史视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public AllergyItemVO addAllergy(Long userId, CreateAllergyDTO dto) {
        // 1、整理过敏原名称，去掉首尾多余空格
        String allergenName = dto.getAllergenName().trim();

        // 2、先查同一用户下是否已经存过该过敏原，避免重复添加
        Long existingCount = healthAllergyMapper.selectCount(
                new LambdaQueryWrapper<HealthAllergy>()
                        .eq(HealthAllergy::getUserId, userId)
                        .eq(HealthAllergy::getAllergenName, allergenName)
        );
        if (existingCount != null && existingCount > 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该过敏史标签已存在");
        }

        // 3、组装实体并落库（并发情况下兜底拦截唯一索引冲突）
        HealthAllergy entity = new HealthAllergy();
        entity.setUserId(userId);
        entity.setAllergenName(allergenName);
        try {
            healthAllergyMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该过敏史标签已存在");
        }
        return new AllergyItemVO(entity.getId(), entity.getAllergenName());
    }

    /**
     * 删除过敏史标签（先查记录再校验是不是本人所有）
     *
     * @param userId 当前登录患者用户 ID
     * @param allergyId 过敏史记录 ID
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public void deleteAllergy(Long userId, Long allergyId) {
        // 1、先按主键查出记录是否存在
        HealthAllergy entity = healthAllergyMapper.selectById(allergyId);
        if (entity == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "过敏史记录不存在");
        }
        // 2、强校验记录归属人，禁止跨用户越权删除
        ensureOwnership(userId, entity.getUserId());
        // 3、执行删除
        healthAllergyMapper.deleteById(allergyId);
    }

    /**
     * 新增慢性病史记录
     *
     * @param userId 当前登录患者用户 ID
     * @param dto 新增慢性病史入参
     * @return 新增后的慢性病史视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public ChronicDiseaseVO addChronicDisease(Long userId, SaveChronicDiseaseDTO dto) {
        // 1、校验确诊年份不能超过今年
        validateDiagnosedYear(dto.getDiagnosedYear());

        // 2、组装慢性病实体并落库
        HealthChronicDisease entity = new HealthChronicDisease();
        entity.setUserId(userId);
        entity.setDiseaseName(dto.getDiseaseName().trim());
        entity.setDiagnosedYear(dto.getDiagnosedYear());
        entity.setRemark(normalizeOptionalText(dto.getRemark()));
        healthChronicDiseaseMapper.insert(entity);

        return toChronicDiseaseVO(entity);
    }

    /**
     * 编辑慢性病史记录（校验记录存在性与当前用户归属）
     *
     * @param userId 当前登录患者用户 ID
     * @param chronicId 慢性病史记录 ID
     * @param dto 编辑慢性病史入参
     * @return 更新后的慢性病史视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public ChronicDiseaseVO updateChronicDisease(Long userId, Long chronicId, SaveChronicDiseaseDTO dto) {
        // 1、校验确诊年份范围
        validateDiagnosedYear(dto.getDiagnosedYear());

        // 2、查询原记录并校验本人归属权
        HealthChronicDisease entity = healthChronicDiseaseMapper.selectById(chronicId);
        if (entity == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "慢性病史记录不存在");
        }
        ensureOwnership(userId, entity.getUserId());

        // 3、更新字段并写回数据库
        entity.setDiseaseName(dto.getDiseaseName().trim());
        entity.setDiagnosedYear(dto.getDiagnosedYear());
        entity.setRemark(normalizeOptionalText(dto.getRemark()));
        healthChronicDiseaseMapper.updateById(entity);

        return toChronicDiseaseVO(entity);
    }

    /**
     * 删除慢性病史记录（校验记录存在性与当前用户归属）
     *
     * @param userId 当前登录患者用户 ID
     * @param chronicId 慢性病史记录 ID
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public void deleteChronicDisease(Long userId, Long chronicId) {
        // 1、查询原记录是否存在
        HealthChronicDisease entity = healthChronicDiseaseMapper.selectById(chronicId);
        if (entity == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "慢性病史记录不存在");
        }
        // 2、强校验本人归属权，防止误删他人数据
        ensureOwnership(userId, entity.getUserId());
        // 3、执行删除
        healthChronicDiseaseMapper.deleteById(chronicId);
    }

    /**
     * 新增家族病史记录
     *
     * @param userId 当前登录患者用户 ID
     * @param dto 新增家族病史入参
     * @return 新增后的家族病史视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public FamilyHistoryVO addFamilyHistory(Long userId, SaveFamilyHistoryDTO dto) {
        // 1、组装家族病史实体并保存
        HealthFamilyHistory entity = new HealthFamilyHistory();
        entity.setUserId(userId);
        entity.setRelation(dto.getRelation().trim());
        entity.setDiseaseName(dto.getDiseaseName().trim());
        entity.setNote(normalizeOptionalText(dto.getNote()));
        healthFamilyHistoryMapper.insert(entity);

        return toFamilyHistoryVO(entity);
    }

    /**
     * 编辑家族病史记录（校验记录存在性与当前用户归属）
     *
     * @param userId 当前登录患者用户 ID
     * @param familyId 家族病史记录 ID
     * @param dto 编辑家族病史入参
     * @return 更新后的家族病史视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public FamilyHistoryVO updateFamilyHistory(Long userId, Long familyId, SaveFamilyHistoryDTO dto) {
        // 1、查出原记录并校验是不是当前用户自己的数据
        HealthFamilyHistory entity = healthFamilyHistoryMapper.selectById(familyId);
        if (entity == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "家族病史记录不存在");
        }
        ensureOwnership(userId, entity.getUserId());

        // 2、更新字段并写回数据库
        entity.setRelation(dto.getRelation().trim());
        entity.setDiseaseName(dto.getDiseaseName().trim());
        entity.setNote(normalizeOptionalText(dto.getNote()));
        healthFamilyHistoryMapper.updateById(entity);

        return toFamilyHistoryVO(entity);
    }

    /**
     * 删除家族病史记录（校验记录存在性与当前用户归属）
     *
     * @param userId 当前登录患者用户 ID
     * @param familyId 家族病史记录 ID
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public void deleteFamilyHistory(Long userId, Long familyId) {
        // 1、查询记录是否存在
        HealthFamilyHistory entity = healthFamilyHistoryMapper.selectById(familyId);
        if (entity == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "家族病史记录不存在");
        }
        // 2、强校验本人归属权
        ensureOwnership(userId, entity.getUserId());
        // 3、执行删除
        healthFamilyHistoryMapper.deleteById(familyId);
    }

    private HealthProfile findProfileByUserId(Long userId) {
        return healthProfileMapper.selectOne(
                new LambdaQueryWrapper<HealthProfile>()
                        .eq(HealthProfile::getUserId, userId)
                        .last("LIMIT 1")
        );
    }

    private void ensureOwnership(Long currentUserId, Long ownerUserId) {
        if (!Objects.equals(currentUserId, ownerUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权操作他人健康档案数据");
        }
    }

    private void validateDiagnosedYear(Integer diagnosedYear) {
        int currentYear = Year.now().getValue();
        if (diagnosedYear == null || diagnosedYear < 1900 || diagnosedYear > currentYear) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "确诊年份须在 1900 至 " + currentYear + " 年之间");
        }
    }

    private String normalizeOptionalText(String raw) {
        return raw == null ? "" : raw.trim();
    }

    private BasicInfoVO toBasicInfoVO(HealthProfile profile) {
        return new BasicInfoVO(
                profile.getRealName() == null ? "" : profile.getRealName(),
                profile.getGender() == null ? "UNKNOWN" : profile.getGender(),
                profile.getBloodType() == null ? "UNKNOWN" : profile.getBloodType(),
                profile.getHeightCm(),
                profile.getWeightKg(),
                profile.getAiReadAuthorized() == null || profile.getAiReadAuthorized() == 1
        );
    }

    private ChronicDiseaseVO toChronicDiseaseVO(HealthChronicDisease entity) {
        return new ChronicDiseaseVO(
                entity.getId(),
                entity.getDiseaseName(),
                entity.getDiagnosedYear(),
                entity.getRemark() == null ? "" : entity.getRemark()
        );
    }

    private FamilyHistoryVO toFamilyHistoryVO(HealthFamilyHistory entity) {
        return new FamilyHistoryVO(
                entity.getId(),
                entity.getRelation(),
                entity.getDiseaseName(),
                entity.getNote() == null ? "" : entity.getNote()
        );
    }
}
