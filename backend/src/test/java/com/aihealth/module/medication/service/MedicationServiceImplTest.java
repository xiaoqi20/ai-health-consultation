package com.aihealth.module.medication.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.config.AppProperties;
import com.aihealth.module.medication.dto.SaveMedicationPlanDTO;
import com.aihealth.module.medication.dto.UpdateMedicationReminderDTO;
import com.aihealth.module.medication.entity.MedicationPlan;
import com.aihealth.module.medication.entity.MedicationRemindLog;
import com.aihealth.module.medication.mapper.MedicationPlanMapper;
import com.aihealth.module.medication.mapper.MedicationRemindLogMapper;
import com.aihealth.module.medication.service.impl.MedicationServiceImpl;
import com.aihealth.module.medication.vo.MedicationListVO;
import com.aihealth.module.medication.vo.MedicationPlanVO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import tools.jackson.databind.ObjectMapper;

/**
 * 用药计划与提醒服务单元测试（校验拦截、频率切换、过期归类、防越权与幂等提醒扫描）
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@ExtendWith(MockitoExtension.class)
class MedicationServiceImplTest {

    @Mock
    private MedicationPlanMapper medicationPlanMapper;
    @Mock
    private MedicationRemindLogMapper medicationRemindLogMapper;

    private AppProperties appProperties;
    private MedicationServiceImpl medicationService;

    @BeforeAll
    static void initMyBatisPlusLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, MedicationPlan.class);
        TableInfoHelper.initTableInfo(assistant, MedicationRemindLog.class);
    }

    @BeforeEach
    void setUp() {
        appProperties = new AppProperties();
        medicationService = new MedicationServiceImpl(
                medicationPlanMapper,
                medicationRemindLogMapper,
                appProperties,
                new ObjectMapper()
        );
    }

    @Test
    @DisplayName("新增自定义用药时应校验正整数步长并排序去重时间点，切换频率时应清除自定义步长")
    void shouldValidateCustomIntervalAndResetOnFreqSwitch() {
        SaveMedicationPlanDTO badDto = new SaveMedicationPlanDTO();
        badDto.setDrugName("阿司匹林");
        badDto.setDosage("1片");
        badDto.setStartDate(LocalDate.now().toString());
        badDto.setFreqType("CUSTOM");
        badDto.setFreqInterval(0);
        badDto.setFreqUnit("DAY");
        badDto.setRemindTimes(List.of("08:00"));

        assertThatThrownBy(() -> medicationService.createPlan(10L, badDto))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("正整数");

        SaveMedicationPlanDTO invalidDateDto = new SaveMedicationPlanDTO();
        invalidDateDto.setDrugName("阿司匹林");
        invalidDateDto.setDosage("1片");
        invalidDateDto.setStartDate("2026-12-10");
        invalidDateDto.setEndDate("2026-12-05");
        invalidDateDto.setFreqType("DAILY");
        invalidDateDto.setRemindTimes(List.of("08:00"));

        assertThatThrownBy(() -> medicationService.createPlan(10L, invalidDateDto))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("结束日期不能早于开始日期");

        doAnswer(inv -> {
            MedicationPlan p = inv.getArgument(0);
            p.setId(101L);
            return 1;
        }).when(medicationPlanMapper).insert(any(MedicationPlan.class));

        SaveMedicationPlanDTO customDto = new SaveMedicationPlanDTO();
        customDto.setDrugName("维生素D");
        customDto.setDosage("1粒");
        customDto.setStartDate(LocalDate.now().toString());
        customDto.setFreqType("CUSTOM");
        customDto.setFreqInterval(3);
        customDto.setFreqUnit("DAY");
        customDto.setRemindTimes(List.of("20:00", "08:00", "08:00"));

        MedicationPlanVO created = medicationService.createPlan(10L, customDto);
        assertThat(created.freqType()).isEqualTo("CUSTOM");
        assertThat(created.freqInterval()).isEqualTo(3);
        assertThat(created.freqLabel()).isEqualTo("每 3 天");
        assertThat(created.remindTimes()).containsExactly("08:00", "20:00");

        // 编辑时切回 DAILY，即使前端误传旧 custom 参数也必须强制归 1
        MedicationPlan stored = MedicationPlan.builder()
                .id(101L)
                .userId(10L)
                .drugName("维生素D")
                .dosage("1粒")
                .startDate(LocalDate.now())
                .freqType("CUSTOM")
                .freqInterval(3)
                .freqUnit("DAY")
                .remindTimesJson("[\"08:00\"]")
                .remark("")
                .remindEnabled(1)
                .wxSubscribeStatus("NOT_ASKED")
                .status("ACTIVE")
                .deleted(0)
                .build();
        when(medicationPlanMapper.selectById(101L)).thenReturn(stored);

        SaveMedicationPlanDTO switchDaily = new SaveMedicationPlanDTO();
        switchDaily.setDrugName("维生素D");
        switchDaily.setDosage("1粒");
        switchDaily.setStartDate(LocalDate.now().toString());
        switchDaily.setFreqType("DAILY");
        switchDaily.setFreqInterval(9);
        switchDaily.setFreqUnit("MONTH");
        switchDaily.setRemindTimes(List.of("09:00"));

        MedicationPlanVO updated = medicationService.updatePlan(10L, 101L, switchDaily);
        assertThat(updated.freqType()).isEqualTo("DAILY");
        assertThat(updated.freqInterval()).isEqualTo(1);
        assertThat(updated.freqUnit()).isEqualTo("DAY");
    }

    @Test
    @DisplayName("列表应自动区分当前用药与已过期用药，且禁止跨用户访问他人用药计划")
    void shouldDistinguishExpiredAndBlockCrossUserAccess() {
        LocalDate today = LocalDate.now();
        MedicationPlan active = MedicationPlan.builder()
                .id(1L)
                .userId(20L)
                .drugName("阿司匹林")
                .dosage("1片")
                .startDate(today.minusDays(1))
                .endDate(null)
                .freqType("DAILY")
                .freqInterval(1)
                .freqUnit("DAY")
                .remindTimesJson("[\"08:00\"]")
                .remark("早餐后")
                .remindEnabled(1)
                .wxSubscribeStatus("NOT_ASKED")
                .status("ACTIVE")
                .build();
        MedicationPlan expired = MedicationPlan.builder()
                .id(2L)
                .userId(20L)
                .drugName("退烧贴")
                .dosage("1贴")
                .startDate(today.minusDays(10))
                .endDate(today.minusDays(2))
                .freqType("DAILY")
                .freqInterval(1)
                .freqUnit("DAY")
                .remindTimesJson("[\"20:00\"]")
                .remark("")
                .remindEnabled(1)
                .wxSubscribeStatus("NOT_ASKED")
                .status("ACTIVE")
                .build();
        when(medicationPlanMapper.selectList(any())).thenReturn(List.of(active, expired));

        MedicationListVO listVO = medicationService.listPlans(20L, "ALL");
        assertThat(listVO.activeCount()).isEqualTo(1L);
        assertThat(listVO.expiredCount()).isEqualTo(1L);
        assertThat(listVO.todayPlans()).hasSize(1);
        assertThat(listVO.todayPlans().get(0).drugName()).isEqualTo("阿司匹林");
        assertThat(listVO.list().get(1).status()).isEqualTo("EXPIRED");

        // 越权访问他人计划返回 40300
        when(medicationPlanMapper.selectById(1L)).thenReturn(active);
        assertThatThrownBy(() -> medicationService.getPlanDetail(99L, 1L))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));

        assertThatThrownBy(() -> medicationService.deletePlan(99L, 1L))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));
    }

    @Test
    @DisplayName("应正确计算每月月底边界与自定义周月周期，并幂等记录到期提醒")
    void shouldMatchCyclesAndDispatchRemindersIdempotently() {
        MedicationPlan monthly31 = MedicationPlan.builder()
                .startDate(LocalDate.of(2026, 1, 31))
                .freqType("MONTHLY")
                .freqInterval(1)
                .freqUnit("MONTH")
                .build();
        assertThat(medicationService.isDueOnDate(monthly31, LocalDate.of(2026, 2, 28))).isTrue();
        assertThat(medicationService.isDueOnDate(monthly31, LocalDate.of(2026, 2, 27))).isFalse();

        MedicationPlan every2Weeks = MedicationPlan.builder()
                .startDate(LocalDate.of(2026, 12, 1))
                .freqType("CUSTOM")
                .freqInterval(2)
                .freqUnit("WEEK")
                .build();
        assertThat(medicationService.isDueOnDate(every2Weeks, LocalDate.of(2026, 12, 15))).isTrue();
        assertThat(medicationService.isDueOnDate(every2Weeks, LocalDate.of(2026, 12, 8))).isFalse();

        LocalDateTime now = LocalDateTime.of(2026, 12, 2, 8, 0);
        MedicationPlan planWithTemplate = MedicationPlan.builder()
                .id(501L)
                .userId(30L)
                .drugName("降压药")
                .dosage("1片")
                .startDate(LocalDate.of(2026, 12, 1))
                .freqType("DAILY")
                .freqInterval(1)
                .freqUnit("DAY")
                .remindTimesJson("[\"08:00\",\"20:00\"]")
                .remindEnabled(1)
                .wxSubscribeStatus("NOT_ASKED")
                .status("ACTIVE")
                .build();
        when(medicationPlanMapper.selectList(any())).thenReturn(List.of(planWithTemplate));
        appProperties.getMedication().setWxTemplateId("tmpl_test_123");

        // 第一次插入成功，第二次同 slot 触发唯一键冲突时静默幂等跳过
        when(medicationRemindLogMapper.insert(any(MedicationRemindLog.class)))
                .thenReturn(1)
                .thenThrow(new DuplicateKeyException("uk_plan_slot"));

        int firstCount = medicationService.scanAndDispatchDueReminders(now);
        int secondCount = medicationService.scanAndDispatchDueReminders(now);

        assertThat(firstCount).isEqualTo(1);
        assertThat(secondCount).isEqualTo(0);

        ArgumentCaptor<MedicationRemindLog> logCaptor = ArgumentCaptor.forClass(MedicationRemindLog.class);
        verify(medicationRemindLogMapper, times(2)).insert(logCaptor.capture());
        MedicationRemindLog saved = logCaptor.getAllValues().get(0);
        assertThat(saved.getChannel()).isEqualTo("WX_SUBSCRIBE");
        assertThat(saved.getSendStatus()).isEqualTo("SKIPPED");
        assertThat(saved.getFailReason()).contains("未完成本次微信订阅消息授权");

        UpdateMedicationReminderDTO badStatus = new UpdateMedicationReminderDTO();
        badStatus.setWxSubscribeStatus("INVALID_ENUM");
        assertThatThrownBy(() -> medicationService.batchUpdateReminder(30L, badStatus))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.BAD_REQUEST.getCode()));
    }
}
