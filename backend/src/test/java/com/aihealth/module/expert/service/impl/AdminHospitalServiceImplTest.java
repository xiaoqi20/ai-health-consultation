package com.aihealth.module.expert.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.expert.dto.SaveHospitalDTO;
import com.aihealth.module.expert.entity.HospitalInfo;
import com.aihealth.module.expert.mapper.HospitalInfoMapper;
import com.aihealth.module.expert.vo.AdminHospitalVO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 管理端附近医院运营服务单元测试
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class AdminHospitalServiceImplTest {

    @Mock
    private HospitalInfoMapper hospitalInfoMapper;

    private AdminHospitalServiceImpl adminHospitalService;

    @BeforeAll
    static void initMyBatisPlusCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, HospitalInfo.class);
    }

    @BeforeEach
    void setUp() {
        adminHospitalService = new AdminHospitalServiceImpl(hospitalInfoMapper);
    }

    @Test
    @DisplayName("分页查询与新增医院应正确映射字段并校验默认启用状态")
    void shouldPageAndCreateHospital() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 6, 9, 0, 0);
        HospitalInfo info = HospitalInfo.builder()
                .id(1L)
                .name("北京协和医院")
                .levelTag("三级甲等")
                .province("北京")
                .city("北京市")
                .address("东城区帅府园一号")
                .phone("010-69156114")
                .businessHours("08:00-17:30")
                .latitude(new BigDecimal("39.913672"))
                .longitude(new BigDecimal("116.416341"))
                .bookingUrl("https://www.pumch.cn")
                .status("ENABLED")
                .createdAt(now)
                .updatedAt(now)
                .build();

        Page<HospitalInfo> page = new Page<>(1, 10);
        page.setRecords(List.of(info));
        page.setTotal(1L);
        when(hospitalInfoMapper.selectPage(any(), any())).thenReturn(page);

        PageVO<AdminHospitalVO> pageResult = adminHospitalService.pageHospitals("协和", "北京市", "ENABLED", 1, 10);
        assertThat(pageResult.total()).isEqualTo(1L);
        assertThat(pageResult.list().get(0).name()).isEqualTo("北京协和医院");

        doAnswer(invocation -> {
            HospitalInfo inserted = invocation.getArgument(0);
            inserted.setId(12L);
            return 1;
        }).when(hospitalInfoMapper).insert(any(HospitalInfo.class));

        SaveHospitalDTO dto = new SaveHospitalDTO();
        dto.setName("上海市第六人民医院");
        dto.setLevelTag("三级甲等");
        dto.setProvince("上海");
        dto.setCity("上海市");
        dto.setAddress("徐汇区宜山路600号");
        dto.setPhone("021-64369181");
        dto.setBusinessHours("24小时急诊");
        dto.setLatitude(new BigDecimal("31.181200"));
        dto.setLongitude(new BigDecimal("121.425800"));
        dto.setBookingUrl("https://www.6thhosp.com");

        AdminHospitalVO created = adminHospitalService.createHospital(dto);
        assertThat(created.id()).isEqualTo(12L);
        assertThat(created.status()).isEqualTo("ENABLED");
    }

    @Test
    @DisplayName("非 http 协议挂号链接与删除不存在医院应抛出 40000 业务异常")
    void shouldRejectInvalidBookingUrlAndMissingHospital() {
        SaveHospitalDTO dto = new SaveHospitalDTO();
        dto.setName("测试医院");
        dto.setProvince("北京");
        dto.setCity("北京市");
        dto.setAddress("测试地址 1 号");
        dto.setLatitude(new BigDecimal("39.900000"));
        dto.setLongitude(new BigDecimal("116.400000"));
        dto.setBookingUrl("ftp://invalid.local");

        assertThatThrownBy(() -> adminHospitalService.createHospital(dto))
                .isInstanceOf(BusinessException.class)
                .extracting("code")
                .isEqualTo(ErrorCode.BAD_REQUEST.getCode());

        when(hospitalInfoMapper.selectById(88L)).thenReturn(null);
        assertThatThrownBy(() -> adminHospitalService.deleteHospital(88L))
                .isInstanceOf(BusinessException.class)
                .extracting("code")
                .isEqualTo(ErrorCode.BAD_REQUEST.getCode());
    }

    @Test
    @DisplayName("切状态与删除医院应正常执行更新与删除")
    void shouldToggleStatusAndDelete() {
        HospitalInfo existing = HospitalInfo.builder()
                .id(3L)
                .name("浙江大学医学院附属第二医院")
                .province("浙江")
                .city("杭州市")
                .address("解放路88号")
                .latitude(new BigDecimal("30.256410"))
                .longitude(new BigDecimal("120.174320"))
                .status("ENABLED")
                .build();
        when(hospitalInfoMapper.selectById(3L)).thenReturn(existing);

        AdminHospitalVO toggled = adminHospitalService.updateHospitalStatus(3L, "DISABLED");
        assertThat(toggled.status()).isEqualTo("DISABLED");
        verify(hospitalInfoMapper).updateById(existing);

        adminHospitalService.deleteHospital(3L);
        verify(hospitalInfoMapper).deleteById(3L);
    }
}
