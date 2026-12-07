package com.aihealth.module.profile.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import com.aihealth.module.profile.service.impl.HealthProfileServiceImpl;
import com.aihealth.module.profile.vo.AllergyItemVO;
import com.aihealth.module.profile.vo.BasicInfoVO;
import com.aihealth.module.profile.vo.ChronicDiseaseVO;
import com.aihealth.module.profile.vo.FamilyHistoryVO;
import com.aihealth.module.profile.vo.HealthArchiveVO;
import java.math.BigDecimal;
import java.time.Year;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 健康档案业务层单元测试（验证空态查询、局部更新、去重拦截与跨用户防越权）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@ExtendWith(MockitoExtension.class)
class HealthProfileServiceImplTest {

    @Mock
    private HealthProfileMapper healthProfileMapper;

    @Mock
    private HealthAllergyMapper healthAllergyMapper;

    @Mock
    private HealthChronicDiseaseMapper healthChronicDiseaseMapper;

    @Mock
    private HealthFamilyHistoryMapper healthFamilyHistoryMapper;

    private HealthProfileServiceImpl profileService;

    @BeforeEach
    void setUp() {
        profileService = new HealthProfileServiceImpl(
                healthProfileMapper,
                healthAllergyMapper,
                healthChronicDiseaseMapper,
                healthFamilyHistoryMapper
        );
    }

    @Test
    @DisplayName("新用户无健康档案时应返回空态数据而不填原型假数据")
    void shouldReturnCleanEmptyArchiveForNewUser() {
        when(healthProfileMapper.selectOne(any())).thenReturn(null);
        when(healthAllergyMapper.selectList(any())).thenReturn(List.of());
        when(healthChronicDiseaseMapper.selectList(any())).thenReturn(List.of());
        when(healthFamilyHistoryMapper.selectList(any())).thenReturn(List.of());

        HealthArchiveVO archive = profileService.getHealthArchive(100L);

        assertThat(archive.basicInfo().realName()).isEmpty();
        assertThat(archive.basicInfo().gender()).isEqualTo("UNKNOWN");
        assertThat(archive.basicInfo().bloodType()).isEqualTo("UNKNOWN");
        assertThat(archive.basicInfo().heightCm()).isNull();
        assertThat(archive.basicInfo().weightKg()).isNull();
        assertThat(archive.basicInfo().aiReadAuthorized()).isFalse();
        assertThat(archive.allergies()).isEmpty();
        assertThat(archive.chronicDiseases()).isEmpty();
        assertThat(archive.familyHistories()).isEmpty();
    }

    @Test
    @DisplayName("首次更新基本信息应自动建档，增量更新只改传入字段")
    void shouldInsertNewProfileAndUpdateIncrementally() {
        when(healthProfileMapper.selectOne(any())).thenReturn(null);

        UpdateBasicInfoDTO firstDto = new UpdateBasicInfoDTO();
        firstDto.setRealName("  张小雨 ");
        firstDto.setGender("MALE");
        firstDto.setHeightCm(new BigDecimal("175.0"));

        BasicInfoVO created = profileService.updateBasicInfo(101L, firstDto);
        assertThat(created.realName()).isEqualTo("张小雨");
        assertThat(created.gender()).isEqualTo("MALE");
        assertThat(created.bloodType()).isEqualTo("UNKNOWN");
        assertThat(created.heightCm()).isEqualByComparingTo("175.0");
        assertThat(created.aiReadAuthorized()).isFalse();
        verify(healthProfileMapper).insert(any(HealthProfile.class));

        HealthProfile existing = new HealthProfile();
        existing.setId(9L);
        existing.setUserId(101L);
        existing.setRealName("张小雨");
        existing.setGender("MALE");
        existing.setBloodType("A");
        existing.setHeightCm(new BigDecimal("175.0"));
        existing.setWeightKg(new BigDecimal("68.5"));
        existing.setAiReadAuthorized(0);
        when(healthProfileMapper.selectOne(any())).thenReturn(existing);

        UpdateBasicInfoDTO enableDto = new UpdateBasicInfoDTO();
        enableDto.setAiReadAuthorized(true);
        BasicInfoVO enabled = profileService.updateBasicInfo(101L, enableDto);
        assertThat(enabled.aiReadAuthorized()).isTrue();

        UpdateBasicInfoDTO secondDto = new UpdateBasicInfoDTO();
        secondDto.setAiReadAuthorized(false);

        BasicInfoVO updated = profileService.updateBasicInfo(101L, secondDto);
        assertThat(updated.realName()).isEqualTo("张小雨");
        assertThat(updated.bloodType()).isEqualTo("A");
        assertThat(updated.aiReadAuthorized()).isFalse();
        verify(healthProfileMapper, org.mockito.Mockito.times(2)).updateById(any(HealthProfile.class));
    }

    @Test
    @DisplayName("数据库已有档案授权字段为空时应默认视为未授权")
    void shouldTreatNullAiReadAuthorizedAsFalse() {
        HealthProfile existing = new HealthProfile();
        existing.setId(12L);
        existing.setUserId(102L);
        existing.setRealName("");
        existing.setGender("UNKNOWN");
        existing.setBloodType("UNKNOWN");
        existing.setAiReadAuthorized(null);
        when(healthProfileMapper.selectOne(any())).thenReturn(existing);
        when(healthAllergyMapper.selectList(any())).thenReturn(List.of());
        when(healthChronicDiseaseMapper.selectList(any())).thenReturn(List.of());
        when(healthFamilyHistoryMapper.selectList(any())).thenReturn(List.of());

        HealthArchiveVO archive = profileService.getHealthArchive(102L);
        assertThat(archive.basicInfo().aiReadAuthorized()).isFalse();
    }

    @Test
    @DisplayName("基本信息全空或纯空白姓名提交应返回 code=40000")
    void shouldRejectEmptyOrBlankBasicInfoUpdate() {
        UpdateBasicInfoDTO emptyDto = new UpdateBasicInfoDTO();
        assertThatThrownBy(() -> profileService.updateBasicInfo(101L, emptyDto))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.BAD_REQUEST.getCode()));

        UpdateBasicInfoDTO blankNameDto = new UpdateBasicInfoDTO();
        blankNameDto.setRealName("   ");
        assertThatThrownBy(() -> profileService.updateBasicInfo(101L, blankNameDto))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.BAD_REQUEST.getCode()));
    }

    @Test
    @DisplayName("过敏史新增成功，重复过敏原拦截返回 40000，跨用户删除返回 40300")
    void shouldHandleAllergyCreateDeduplicateAndOwnershipCheck() {
        when(healthAllergyMapper.selectCount(any())).thenReturn(0L);
        doAnswer(inv -> {
            HealthAllergy arg = inv.getArgument(0);
            arg.setId(51L);
            return 1;
        }).when(healthAllergyMapper).insert(any(HealthAllergy.class));

        CreateAllergyDTO dto = new CreateAllergyDTO();
        dto.setAllergenName(" 青霉素 ");
        AllergyItemVO created = profileService.addAllergy(101L, dto);
        assertThat(created.id()).isEqualTo(51L);
        assertThat(created.allergenName()).isEqualTo("青霉素");

        when(healthAllergyMapper.selectCount(any())).thenReturn(1L);
        assertThatThrownBy(() -> profileService.addAllergy(101L, dto))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.BAD_REQUEST.getCode()));

        HealthAllergy otherOwnerRecord = new HealthAllergy();
        otherOwnerRecord.setId(51L);
        otherOwnerRecord.setUserId(202L);
        otherOwnerRecord.setAllergenName("青霉素");
        when(healthAllergyMapper.selectById(51L)).thenReturn(otherOwnerRecord);

        assertThatThrownBy(() -> profileService.deleteAllergy(101L, 51L))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));
    }

    @Test
    @DisplayName("慢性病史未来年份拦截返回 40000，跨用户编辑或删除返回 40300")
    void shouldValidateChronicYearAndEnforceOwnership() {
        SaveChronicDiseaseDTO futureDto = new SaveChronicDiseaseDTO();
        futureDto.setDiseaseName("高血压");
        futureDto.setDiagnosedYear(Year.now().getValue() + 1);

        assertThatThrownBy(() -> profileService.addChronicDisease(101L, futureDto))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.BAD_REQUEST.getCode()));

        SaveChronicDiseaseDTO validDto = new SaveChronicDiseaseDTO();
        validDto.setDiseaseName("高血压");
        validDto.setDiagnosedYear(2022);
        validDto.setRemark("每日早晚监测");

        HealthChronicDisease otherRecord = new HealthChronicDisease();
        otherRecord.setId(88L);
        otherRecord.setUserId(999L);
        otherRecord.setDiseaseName("糖尿病");
        otherRecord.setDiagnosedYear(2020);
        when(healthChronicDiseaseMapper.selectById(88L)).thenReturn(otherRecord);

        assertThatThrownBy(() -> profileService.updateChronicDisease(101L, 88L, validDto))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));

        assertThatThrownBy(() -> profileService.deleteChronicDisease(101L, 88L))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));
    }

    @Test
    @DisplayName("家族病史增改删及跨用户防越权应正常生效")
    void shouldHandleFamilyHistoryCrudAndOwnership() {
        doAnswer(inv -> {
            HealthFamilyHistory arg = inv.getArgument(0);
            arg.setId(77L);
            return 1;
        }).when(healthFamilyHistoryMapper).insert(any(HealthFamilyHistory.class));

        SaveFamilyHistoryDTO createDto = new SaveFamilyHistoryDTO();
        createDto.setRelation("FATHER");
        createDto.setDiseaseName("高血压");
        createDto.setNote(" 约 50 岁确诊 ");

        FamilyHistoryVO created = profileService.addFamilyHistory(101L, createDto);
        assertThat(created.id()).isEqualTo(77L);
        assertThat(created.relation()).isEqualTo("FATHER");
        assertThat(created.note()).isEqualTo("约 50 岁确诊");

        HealthFamilyHistory ownRecord = new HealthFamilyHistory();
        ownRecord.setId(77L);
        ownRecord.setUserId(101L);
        when(healthFamilyHistoryMapper.selectById(77L)).thenReturn(ownRecord);

        ChronicDiseaseVO unused = new ChronicDiseaseVO(1L, "占位", 2022, "");
        assertThat(unused.diagnosedYear()).isEqualTo(2022);

        SaveFamilyHistoryDTO updateDto = new SaveFamilyHistoryDTO();
        updateDto.setRelation("MOTHER");
        updateDto.setDiseaseName("糖尿病");
        FamilyHistoryVO updated = profileService.updateFamilyHistory(101L, 77L, updateDto);
        assertThat(updated.relation()).isEqualTo("MOTHER");
        assertThat(updated.diseaseName()).isEqualTo("糖尿病");

        HealthFamilyHistory otherRecord = new HealthFamilyHistory();
        otherRecord.setId(78L);
        otherRecord.setUserId(303L);
        when(healthFamilyHistoryMapper.selectById(78L)).thenReturn(otherRecord);

        assertThatThrownBy(() -> profileService.deleteFamilyHistory(101L, 78L))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));
    }
}
