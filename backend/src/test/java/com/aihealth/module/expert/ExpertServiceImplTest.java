package com.aihealth.module.expert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.auth.service.UserService;
import com.aihealth.module.expert.dto.CreateExpertOrderDTO;
import com.aihealth.module.expert.dto.SendExpertMessageDTO;
import com.aihealth.module.expert.entity.ExpertConsultMessage;
import com.aihealth.module.expert.entity.ExpertConsultOrder;
import com.aihealth.module.expert.entity.ExpertProfile;
import com.aihealth.module.expert.mapper.ExpertConsultMessageMapper;
import com.aihealth.module.expert.mapper.ExpertConsultOrderMapper;
import com.aihealth.module.expert.mapper.ExpertProfileMapper;
import com.aihealth.module.expert.service.impl.ExpertServiceImpl;
import com.aihealth.module.expert.vo.ExpertOrderVO;
import com.aihealth.module.expert.vo.ExpertSummaryVO;
import com.aihealth.module.expert.vo.SendExpertMessageResultVO;
import com.aihealth.module.subscription.service.PointsLedgerService;
import com.aihealth.module.subscription.vo.PointsConsumeResultVO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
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
 * 在线专家服务单元测试（覆盖筛选排序、积分确认、服务开关拦截、会话复用与越权保护）
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@ExtendWith(MockitoExtension.class)
class ExpertServiceImplTest {

    @Mock
    private ExpertProfileMapper expertProfileMapper;
    @Mock
    private ExpertConsultOrderMapper expertConsultOrderMapper;
    @Mock
    private ExpertConsultMessageMapper expertConsultMessageMapper;
    @Mock
    private PointsLedgerService pointsLedgerService;
    @Mock
    private UserService userService;

    private ExpertServiceImpl expertService;

    @BeforeAll
    static void initMyBatisPlusCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ExpertProfile.class);
        TableInfoHelper.initTableInfo(assistant, ExpertConsultOrder.class);
        TableInfoHelper.initTableInfo(assistant, ExpertConsultMessage.class);
    }

    @BeforeEach
    void setUp() {
        expertService = new ExpertServiceImpl(
                expertProfileMapper,
                expertConsultOrderMapper,
                expertConsultMessageMapper,
                pointsLedgerService,
                userService,
                new ObjectMapper()
        );
    }

    @Test
    @DisplayName("专家列表应支持城市、科室、关键词筛选并按问诊量或评分正确排序")
    void shouldFilterAndSortExperts() {
        ExpertProfile e1 = buildExpert(1L, "张志明", "内科", "北京", "4.90", 2100);
        ExpertProfile e2 = buildExpert(2L, "陈思远", "儿科", "上海", "4.98", 3200);
        ExpertProfile e3 = buildExpert(3L, "赵敏慧", "内科", "北京", "4.96", 1500);
        when(expertProfileMapper.selectList(any())).thenReturn(List.of(e1, e2, e3));

        PageVO<ExpertSummaryVO> byCityAndDept = expertService.listExperts("北京", "内科", "RATING", null, 1, 10);
        assertThat(byCityAndDept.total()).isEqualTo(2);
        assertThat(byCityAndDept.list()).extracting(ExpertSummaryVO::name).containsExactly("赵敏慧", "张志明");

        PageVO<ExpertSummaryVO> byCount = expertService.listExperts("全国", "全部科室", "CONSULT_COUNT", "儿科", 1, 10);
        assertThat(byCount.total()).isEqualTo(1);
        assertThat(byCount.list().get(0).name()).isEqualTo("陈思远");
    }

    @Test
    @DisplayName("未勾选确认扣分或请求未开放的语音视频服务时应拒绝建单")
    void shouldRejectUnconfirmedOrDisabledConsultType() {
        assertThatThrownBy(() -> expertService.createConsultOrder(
                100L, 1L, new CreateExpertOrderDTO("TEXT", "req-1", false)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("确认");

        ExpertProfile expert = buildExpert(1L, "张志明", "内科", "北京", "4.95", 2860);
        when(expertProfileMapper.selectById(1L)).thenReturn(expert);

        assertThatThrownBy(() -> expertService.createConsultOrder(
                100L, 1L, new CreateExpertOrderDTO("VOICE", "req-2", true)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("语音/视频咨询将在服务商");

        verify(pointsLedgerService, never()).consumePoints(any(), anyInt(), anyString(), any(), anyString(), anyString());
        verify(expertConsultOrderMapper, never()).insert(any(ExpertConsultOrder.class));
    }

    @Test
    @DisplayName("积分不足扣减失败时绝对不能创建咨询订单")
    void shouldNotCreateOrderWhenPointsInsufficient() {
        ExpertProfile expert = buildExpert(1L, "张志明", "内科", "北京", "4.95", 2860);
        when(expertProfileMapper.selectById(1L)).thenReturn(expert);
        when(expertConsultOrderMapper.selectOne(any())).thenReturn(null);
        when(pointsLedgerService.consumePoints(any(), anyInt(), anyString(), any(), anyString(), anyString()))
                .thenThrow(new BusinessException(ErrorCode.BAD_REQUEST, "当前可用积分不足"));

        assertThatThrownBy(() -> expertService.createConsultOrder(
                100L, 1L, new CreateExpertOrderDTO("TEXT", "req-poor", true)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("积分不足");

        verify(expertConsultOrderMapper, never()).insert(any(ExpertConsultOrder.class));
        verify(expertConsultMessageMapper, never()).insert(any(ExpertConsultMessage.class));
    }

    @Test
    @DisplayName("确认下单应扣分建单并初始化规则提示与欢迎消息；再次发起同一专家会话应直接复用")
    void shouldCreateOrderAndReuseActiveSession() {
        ExpertProfile expert = buildExpert(1L, "张志明", "内科", "北京", "4.95", 2860);
        when(expertProfileMapper.selectById(1L)).thenReturn(expert);
        when(expertConsultOrderMapper.selectOne(any())).thenReturn(null);
        when(pointsLedgerService.consumePoints(any(), anyInt(), anyString(), any(), anyString(), anyString()))
                .thenReturn(new PointsConsumeResultVO(801L, -10, 290, false));
        doAnswer(invocation -> {
            ExpertConsultOrder order = invocation.getArgument(0);
            order.setId(901L);
            return 1;
        }).when(expertConsultOrderMapper).insert(any(ExpertConsultOrder.class));
        AtomicLong msgSeq = new AtomicLong(1);
        doAnswer(invocation -> {
            ExpertConsultMessage msg = invocation.getArgument(0);
            msg.setId(msgSeq.getAndIncrement());
            return 1;
        }).when(expertConsultMessageMapper).insert(any(ExpertConsultMessage.class));

        ExpertOrderVO created = expertService.createConsultOrder(
                100L, 1L, new CreateExpertOrderDTO("TEXT", "req-ok", true));

        assertThat(created.id()).isEqualTo(901L);
        assertThat(created.pointsCost()).isEqualTo(10);
        assertThat(created.ledgerId()).isEqualTo(801L);
        assertThat(created.userPointsBalance()).isEqualTo(290);
        verify(expertProfileMapper).incrementConsultCount(1L);
        verify(expertConsultMessageMapper, org.mockito.Mockito.times(2))
                .insert(any(ExpertConsultMessage.class));

        ExpertConsultOrder active = ExpertConsultOrder.builder()
                .id(901L)
                .orderNo(created.orderNo())
                .userId(100L)
                .expertId(1L)
                .consultType("TEXT")
                .pointsCost(10)
                .ledgerId(801L)
                .status("ACTIVE")
                .startedAt(LocalDateTime.now())
                .build();
        when(expertConsultOrderMapper.selectOne(any())).thenReturn(active);
        when(userService.getPointsBalance(100L)).thenReturn(290);

        ExpertOrderVO reused = expertService.createConsultOrder(
                100L, 1L, new CreateExpertOrderDTO("TEXT", "req-again", true));
        assertThat(reused.id()).isEqualTo(901L);
        verify(pointsLedgerService, org.mockito.Mockito.times(1))
                .consumePoints(any(), anyInt(), anyString(), any(), anyString(), anyString());
    }

    @Test
    @DisplayName("跨用户访问会话应抛出 FORBIDDEN；已结束会话禁止再发消息；急诊词触发安全就医提示")
    void shouldEnforceOwnershipAndCompletedGuardAndEmergencyReply() {
        ExpertConsultOrder otherOrder = ExpertConsultOrder.builder()
                .id(902L)
                .userId(200L)
                .expertId(1L)
                .status("ACTIVE")
                .build();
        when(expertConsultOrderMapper.selectById(902L)).thenReturn(otherOrder);

        assertThatThrownBy(() -> expertService.getOrderDetail(100L, 902L))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));

        ExpertConsultOrder completedOrder = ExpertConsultOrder.builder()
                .id(903L)
                .userId(100L)
                .expertId(1L)
                .status("COMPLETED")
                .build();
        when(expertConsultOrderMapper.selectById(903L)).thenReturn(completedOrder);

        assertThatThrownBy(() -> expertService.sendMessage(100L, 903L, new SendExpertMessageDTO("还想追问一下")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已结束");

        ExpertConsultOrder activeOrder = ExpertConsultOrder.builder()
                .id(904L)
                .userId(100L)
                .expertId(1L)
                .status("ACTIVE")
                .build();
        when(expertConsultOrderMapper.selectById(904L)).thenReturn(activeOrder);
        when(expertProfileMapper.selectById(1L)).thenReturn(buildExpert(1L, "张志明", "内科", "北京", "4.95", 2860));
        AtomicLong msgId = new AtomicLong(10);
        doAnswer(invocation -> {
            ExpertConsultMessage msg = invocation.getArgument(0);
            msg.setId(msgId.getAndIncrement());
            return 1;
        }).when(expertConsultMessageMapper).insert(any(ExpertConsultMessage.class));

        SendExpertMessageResultVO replyResult = expertService.sendMessage(
                100L, 904L, new SendExpertMessageDTO("我突然觉得胸痛伴呼吸困难"));
        assertThat(replyResult.expertMessage().content()).contains("120").contains("急诊");
    }

    private ExpertProfile buildExpert(
            Long id,
            String name,
            String dept,
            String city,
            String rating,
            int count
    ) {
        return ExpertProfile.builder()
                .id(id)
                .name(name)
                .avatarUrl("")
                .title("主任医师")
                .department(dept)
                .hospitalName("测试三甲医院")
                .province(city)
                .city(city)
                .rating(new BigDecimal(rating))
                .consultCount(count)
                .specialtyTagsJson("[\"高血压管理\",\"慢病随访\"]")
                .bio("专注慢病健康管理")
                .textConsultPoints(10)
                .voiceEnabled(0)
                .videoEnabled(0)
                .status("ONLINE")
                .deleted(0)
                .build();
    }
}
