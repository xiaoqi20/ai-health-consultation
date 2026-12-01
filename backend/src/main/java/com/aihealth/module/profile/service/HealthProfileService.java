package com.aihealth.module.profile.service;

import com.aihealth.module.profile.dto.CreateAllergyDTO;
import com.aihealth.module.profile.dto.SaveChronicDiseaseDTO;
import com.aihealth.module.profile.dto.SaveFamilyHistoryDTO;
import com.aihealth.module.profile.dto.UpdateBasicInfoDTO;
import com.aihealth.module.profile.vo.AllergyItemVO;
import com.aihealth.module.profile.vo.BasicInfoVO;
import com.aihealth.module.profile.vo.ChronicDiseaseVO;
import com.aihealth.module.profile.vo.FamilyHistoryVO;
import com.aihealth.module.profile.vo.HealthArchiveVO;

/**
 * 患者个人健康档案业务接口（所有操作均强制按当前登录 userId 隔离）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
public interface HealthProfileService {

    /**
     * 获取当前登录用户的完整健康档案（基本信息、过敏史、慢性病史、家族病史）
     *
     * @param userId 当前登录患者用户 ID
     * @return 完整健康档案总览
     * @author xiaoqi
     * @date 2026-12-01
     */
    HealthArchiveVO getHealthArchive(Long userId);

    /**
     * 增量更新当前用户的基本信息或 AI 读取授权开关（无档案记录时自动创建）
     *
     * @param userId 当前登录患者用户 ID
     * @param dto 基本信息更新入参
     * @return 更新后的基本信息视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    BasicInfoVO updateBasicInfo(Long userId, UpdateBasicInfoDTO dto);

    /**
     * 为当前用户新增一条过敏史标签
     *
     * @param userId 当前登录患者用户 ID
     * @param dto 新增过敏史入参
     * @return 新增后的过敏史标签视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    AllergyItemVO addAllergy(Long userId, CreateAllergyDTO dto);

    /**
     * 删除当前用户的指定过敏史标签（校验记录归属权）
     *
     * @param userId 当前登录患者用户 ID
     * @param allergyId 过敏史记录 ID
     * @author xiaoqi
     * @date 2026-12-01
     */
    void deleteAllergy(Long userId, Long allergyId);

    /**
     * 为当前用户新增一条慢性病史记录
     *
     * @param userId 当前登录患者用户 ID
     * @param dto 新增慢性病史入参
     * @return 新增后的慢性病史视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    ChronicDiseaseVO addChronicDisease(Long userId, SaveChronicDiseaseDTO dto);

    /**
     * 编辑当前用户的指定慢性病史记录（校验记录归属权）
     *
     * @param userId 当前登录患者用户 ID
     * @param chronicId 慢性病史记录 ID
     * @param dto 编辑慢性病史入参
     * @return 更新后的慢性病史视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    ChronicDiseaseVO updateChronicDisease(Long userId, Long chronicId, SaveChronicDiseaseDTO dto);

    /**
     * 删除当前用户的指定慢性病史记录（校验记录归属权）
     *
     * @param userId 当前登录患者用户 ID
     * @param chronicId 慢性病史记录 ID
     * @author xiaoqi
     * @date 2026-12-01
     */
    void deleteChronicDisease(Long userId, Long chronicId);

    /**
     * 为当前用户新增一条家族病史记录
     *
     * @param userId 当前登录患者用户 ID
     * @param dto 新增家族病史入参
     * @return 新增后的家族病史视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    FamilyHistoryVO addFamilyHistory(Long userId, SaveFamilyHistoryDTO dto);

    /**
     * 编辑当前用户的指定家族病史记录（校验记录归属权）
     *
     * @param userId 当前登录患者用户 ID
     * @param familyId 家族病史记录 ID
     * @param dto 编辑家族病史入参
     * @return 更新后的家族病史视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    FamilyHistoryVO updateFamilyHistory(Long userId, Long familyId, SaveFamilyHistoryDTO dto);

    /**
     * 删除当前用户的指定家族病史记录（校验记录归属权）
     *
     * @param userId 当前登录患者用户 ID
     * @param familyId 家族病史记录 ID
     * @author xiaoqi
     * @date 2026-12-01
     */
    void deleteFamilyHistory(Long userId, Long familyId);
}
