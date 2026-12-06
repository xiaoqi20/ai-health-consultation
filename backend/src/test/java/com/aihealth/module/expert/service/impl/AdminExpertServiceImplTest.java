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
import com.aihealth.module.expert.dto.SaveExpertDTO;
import com.aihealth.module.expert.entity.ExpertProfile;
import com.aihealth.module.expert.mapper.ExpertProfileMapper;
import com.aihealth.module.expert.vo.AdminExpertVO;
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
import tools.jackson.databind.ObjectMapper;

/**
 * 管理端在线专家运营服务单元测试
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class AdminExpertServiceImplTest {

    @Mock
    private ExpertProfileMapper expertProfileMapper;

    private AdminExpertServiceImpl adminExpertService;

    /**
     * 初始化 MyBatis-Plus 实体元数据缓存
     *
     * @author xiaoqi
     * @date 2026-12-06
     */
    @BeforeAll
    static void initMyBatisPlusCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ExpertProfile.class);
    }

    @BeforeEach
    void setUp() {
        adminExpertService = new AdminExpertServiceImpl(expertProfileMapper, new ObjectMapper());
    }

    @Test
    @DisplayName("分页查询应返回解析好擅长标签的专家视图列表")
    void shouldPageExperts() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 6, 10, 0, 0);
        ExpertProfile profile = ExpertProfile.builder()
                .id(1L)
                .name("张明远")
                .avatarUrl("")
                .title("主任医师")
                .department("心内科")
                .hospitalName("北京协和医院")
                .province("北京")
                .city("北京市")
                .rating(new BigDecimal("4.95"))
                .consultCount(128)
                .specialtyTagsJson("[\"高血压管理\",\"冠心病随访\"]")
                .bio("长期从事心血管慢病管理")
                .textConsultPoints(10)
                .voiceEnabled(1)
                .videoEnabled(0)
                .status("ONLINE")
                .deleted(0)
                .createdAt(now)
                .updatedAt(now)
                .build();

        Page<ExpertProfile> page = new Page<>(1, 10);
        page.setRecords(List.of(profile));
        page.setTotal(1L);
        when(expertProfileMapper.selectPage(any(), any())).thenReturn(page);

        PageVO<AdminExpertVO> result = adminExpertService.pageExperts("张", "心内科", "北京市", "ONLINE", 1, 10);

        assertThat(result.total()).isEqualTo(1L);
        assertThat(result.list()).hasSize(1);
        AdminExpertVO vo = result.list().get(0);
        assertThat(vo.specialtyTags()).containsExactly("高血压管理", "冠心病随访");
        assertThat(vo.voiceEnabled()).isTrue();
        assertThat(vo.videoEnabled()).isFalse();
    }

    @Test
    @DisplayName("新增专家应去重擅长标签并补齐默认评分与接诊状态")
    void shouldCreateExpertWithSanitizedTags() {
        doAnswer(invocation -> {
            ExpertProfile inserted = invocation.getArgument(0);
            inserted.setId(21L);
            return 1;
        }).when(expertProfileMapper).insert(any(ExpertProfile.class));

        SaveExpertDTO dto = new SaveExpertDTO();
        dto.setName("李清");
        dto.setAvatarUrl("https://cdn.example.com/avatar.png");
        dto.setTitle("副主任医师");
        dto.setDepartment("内分泌科");
        dto.setHospitalName("上海瑞金医院");
        dto.setProvince("上海");
        dto.setCity("上海市");
        dto.setSpecialtyTags(List.of(" 糖尿病饮食 ", "糖尿病饮食", "甲状腺结节随访"));
        dto.setBio("专注内分泌代谢健康管理");
        dto.setTextConsultPoints(15);
        dto.setVoiceEnabled(true);
        dto.setVideoEnabled(false);

        AdminExpertVO created = adminExpertService.createExpert(dto);

        assertThat(created.id()).isEqualTo(21L);
        assertThat(created.specialtyTags()).containsExactly("糖尿病饮食", "甲状腺结节随访");
        assertThat(created.status()).isEqualTo("ONLINE");
        assertThat(created.rating()).isEqualByComparingTo("5.00");
        assertThat(created.consultCount()).isEqualTo(0);
    }

    @Test
    @DisplayName("非法头像协议或不存在的专家操作应抛出 40000 业务异常")
    void shouldRejectInvalidAvatarAndMissingExpert() {
        SaveExpertDTO dto = new SaveExpertDTO();
        dto.setName("王芳");
        dto.setAvatarUrl("javascript:alert(1)");
        dto.setTitle("主治医师");
        dto.setDepartment("呼吸内科");
        dto.setHospitalName("广州医科大学附属第一医院");
        dto.setProvince("广东");
        dto.setCity("广州市");
        dto.setSpecialtyTags(List.of("慢阻肺随访"));
        dto.setTextConsultPoints(10);

        assertThatThrownBy(() -> adminExpertService.createExpert(dto))
                .isInstanceOf(BusinessException.class)
                .extracting("code")
                .isEqualTo(ErrorCode.BAD_REQUEST.getCode());

        when(expertProfileMapper.selectById(999L)).thenReturn(null);
        assertThatThrownBy(() -> adminExpertService.deleteExpert(999L))
                .isInstanceOf(BusinessException.class)
                .extracting("code")
                .isEqualTo(ErrorCode.BAD_REQUEST.getCode());
    }

    @Test
    @DisplayName("切换接诊状态与逻辑删除应正确落库")
    void shouldUpdateStatusAndSoftDelete() {
        ExpertProfile existing = ExpertProfile.builder()
                .id(5L)
                .name("周医生")
                .title("主任医师")
                .department("神经内科")
                .hospitalName("浙江大学医学院附属第一医院")
                .province("浙江")
                .city("杭州市")
                .specialtyTagsJson("[\"头痛随访\"]")
                .textConsultPoints(12)
                .status("ONLINE")
                .build();
        when(expertProfileMapper.selectById(5L)).thenReturn(existing);

        AdminExpertVO updated = adminExpertService.updateExpertStatus(5L, "OFFLINE");
        assertThat(updated.status()).isEqualTo("OFFLINE");
        verify(expertProfileMapper).updateById(existing);

        adminExpertService.deleteExpert(5L);
        verify(expertProfileMapper).deleteById(5L);
    }
}
