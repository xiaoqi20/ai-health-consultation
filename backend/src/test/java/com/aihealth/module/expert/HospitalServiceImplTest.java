package com.aihealth.module.expert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.aihealth.module.expert.entity.HospitalInfo;
import com.aihealth.module.expert.mapper.HospitalInfoMapper;
import com.aihealth.module.expert.service.impl.HospitalServiceImpl;
import com.aihealth.module.expert.vo.HospitalListVO;
import com.aihealth.module.expert.vo.HospitalVO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.math.BigDecimal;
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
 * 附近医院服务单元测试（覆盖距离计算排序、定位拒权回退与未接入挂号说明）
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@ExtendWith(MockitoExtension.class)
class HospitalServiceImplTest {

    @Mock
    private HospitalInfoMapper hospitalInfoMapper;

    private HospitalServiceImpl hospitalService;

    @BeforeAll
    static void initMyBatisPlusCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, HospitalInfo.class);
    }

    @BeforeEach
    void setUp() {
        hospitalService = new HospitalServiceImpl(hospitalInfoMapper);
    }

    @Test
    @DisplayName("传入有效经纬度时应使用球面距离由近及远排序并格式化单位")
    void shouldSortByDistanceWhenCoordinateValid() {
        HospitalInfo shanghai = buildHospital(1L, "上海瑞金医院", "上海", "31.211640", "121.467520", "");
        HospitalInfo beijing = buildHospital(2L, "北京协和医院", "北京", "39.912310", "116.416020", "");
        when(hospitalInfoMapper.selectList(any())).thenReturn(List.of(shanghai, beijing));

        // 传入北京协和附近坐标（约 500 米内）
        HospitalListVO result = hospitalService.listNearbyHospitals(39.9140, 116.4160, null, null, 1, 10);

        assertThat(result.distanceAvailable()).isTrue();
        assertThat(result.list()).hasSize(2);
        HospitalVO nearest = result.list().get(0);
        assertThat(nearest.name()).isEqualTo("北京协和医院");
        assertThat(nearest.distanceText()).endsWith("m");
        assertThat(nearest.bookingAvailable()).isFalse();
        assertThat(nearest.bookingNotice()).contains("暂未接入");
    }

    @Test
    @DisplayName("未传坐标或拒绝定位时不得伪造距离，并支持城市与关键词替代筛选")
    void shouldFallbackWhenLocationMissingAndFilterByCityKeyword() {
        HospitalInfo shanghai = buildHospital(1L, "上海瑞金医院", "上海", "31.211640", "121.467520", "");
        HospitalInfo beijing = buildHospital(2L, "北京协和医院", "北京", "39.912310", "116.416020", "");
        when(hospitalInfoMapper.selectList(any())).thenReturn(List.of(shanghai, beijing));

        HospitalListVO result = hospitalService.listNearbyHospitals(null, null, "上海", "瑞金", 1, 10);

        assertThat(result.distanceAvailable()).isFalse();
        assertThat(result.availableCities()).containsExactly("全部", "上海", "北京");
        assertThat(result.list()).hasSize(1);
        assertThat(result.list().get(0).distanceKm()).isNull();
        assertThat(result.list().get(0).distanceText()).isEqualTo("距离暂不可用");
    }

    private HospitalInfo buildHospital(
            Long id,
            String name,
            String city,
            String lat,
            String lng,
            String bookingUrl
    ) {
        return HospitalInfo.builder()
                .id(id)
                .name(name)
                .levelTag("三级甲等")
                .province(city)
                .city(city)
                .address(city + "测试地址 1 号")
                .phone("010-12345678")
                .businessHours("门诊 08:00-17:00")
                .latitude(new BigDecimal(lat))
                .longitude(new BigDecimal(lng))
                .bookingUrl(bookingUrl)
                .status("ENABLED")
                .build();
    }
}
