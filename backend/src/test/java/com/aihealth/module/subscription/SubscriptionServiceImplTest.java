package com.aihealth.module.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.module.auth.service.UserService;
import com.aihealth.module.auth.vo.UserMemberSnapshotVO;
import com.aihealth.module.subscription.dto.CreateSubscriptionOrderDTO;
import com.aihealth.module.subscription.entity.PointsLedger;
import com.aihealth.module.subscription.entity.SubscriptionPlan;
import com.aihealth.module.subscription.entity.UserSubscription;
import com.aihealth.module.subscription.mapper.SubscriptionPlanMapper;
import com.aihealth.module.subscription.mapper.UserSubscriptionMapper;
import com.aihealth.module.subscription.service.PointsLedgerService;
import com.aihealth.module.subscription.service.impl.SubscriptionServiceImpl;
import com.aihealth.module.subscription.vo.PointsGrantResultVO;
import com.aihealth.module.subscription.vo.RestoreSubscriptionResultVO;
import com.aihealth.module.subscription.vo.SubscriptionOrderResultVO;
import com.aihealth.module.subscription.vo.SubscriptionOverviewVO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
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
 * 会员订阅服务单元测试（覆盖总览、开通发 300 积分、幂等、顺延、取消与恢复购买）
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@ExtendWith(MockitoExtension.class)
class SubscriptionServiceImplTest {

    @Mock
    private SubscriptionPlanMapper subscriptionPlanMapper;

    @Mock
    private UserSubscriptionMapper userSubscriptionMapper;

    @Mock
    private PointsLedgerService pointsLedgerService;

    @Mock
    private UserService userService;

    private SubscriptionServiceImpl subscriptionService;

    @BeforeAll
    static void initMyBatisPlusCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SubscriptionPlan.class);
        TableInfoHelper.initTableInfo(assistant, UserSubscription.class);
        TableInfoHelper.initTableInfo(assistant, PointsLedger.class);
    }

    @BeforeEach
    void setUp() {
        subscriptionService = new SubscriptionServiceImpl(
                subscriptionPlanMapper,
                userSubscriptionMapper,
                pointsLedgerService,
                userService,
                new ObjectMapper()
        );
    }

    @Test
    @DisplayName("获取订阅总览应返回 300 积分口径方案与当前会员状态")
    void shouldReturnOverviewWith300PointsPlan() {
        when(userService.getUserMemberSnapshot(100L)).thenReturn(
                new UserMemberSnapshotVO(100L, "章小雨", "159****9998", "FREE", null, 20)
        );
        when(subscriptionPlanMapper.selectList(any())).thenReturn(List.of(buildDefaultPlan()));
        when(userSubscriptionMapper.selectOne(any())).thenReturn(null);

        SubscriptionOverviewVO overview = subscriptionService.getOverview(100L);

        assertThat(overview.memberStatus()).isEqualTo("FREE");
        assertThat(overview.isVipActive()).isFalse();
        assertThat(overview.pointsBalance()).isEqualTo(20);
        assertThat(overview.accountDisplay()).isEqualTo("章小雨 (159****9998)");
        assertThat(overview.plans()).hasSize(1);
        assertThat(overview.plans().get(0).monthlyPointsGrant()).isEqualTo(300);
        assertThat(overview.plans().get(0).priceAmount()).isEqualByComparingTo("19.90");
    }

    @Test
    @DisplayName("未勾选协议时应拒绝创建订阅订单")
    void shouldRejectOrderWhenTermsNotAgreed() {
        CreateSubscriptionOrderDTO dto = new CreateSubscriptionOrderDTO(
                "MONTHLY_VIP_300",
                "MOCK_WECHAT",
                false,
                "req-not-agreed"
        );

        assertThatThrownBy(() -> subscriptionService.createOrder(100L, dto))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("协议");

        verify(userSubscriptionMapper, never()).insert(any(UserSubscription.class));
    }

    @Test
    @DisplayName("首次开通订阅应建单并幂等发放 300 积分且升级为 VIP")
    void shouldCreateOrderGrant300PointsAndActivateVip() {
        SubscriptionPlan plan = buildDefaultPlan();
        when(subscriptionPlanMapper.selectOne(any())).thenReturn(plan);
        when(pointsLedgerService.findByIdempotencyKeyForUser(100L, "SUB_GRANT:100:req-1")).thenReturn(null);
        when(userSubscriptionMapper.selectOne(any())).thenReturn(null);
        doAnswer(invocation -> {
            UserSubscription sub = invocation.getArgument(0);
            sub.setId(701L);
            return 1;
        }).when(userSubscriptionMapper).insert(any(UserSubscription.class));
        when(pointsLedgerService.grantPoints(
                eq(100L),
                eq(300),
                eq("SUB_GRANT"),
                eq("SUBSCRIPTION"),
                eq(701L),
                eq("SUB_GRANT:100:req-1"),
                any()
        )).thenReturn(new PointsGrantResultVO(801L, 300, 320, false));

        CreateSubscriptionOrderDTO dto = new CreateSubscriptionOrderDTO(
                "MONTHLY_VIP_300",
                "MOCK_WECHAT",
                true,
                "req-1"
        );
        SubscriptionOrderResultVO result = subscriptionService.createOrder(100L, dto);

        assertThat(result.grantedPoints()).isEqualTo(300);
        assertThat(result.pointsBalance()).isEqualTo(320);
        assertThat(result.memberStatus()).isEqualTo("VIP");
        assertThat(result.idempotentHit()).isFalse();
        assertThat(result.subscription().id()).isEqualTo(701L);
        assertThat(result.subscription().payChannelLabel()).isEqualTo("微信支付");
        verify(userService).updateMemberStatus(eq(100L), eq("VIP"), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("重复提交相同请求标识时应命中幂等结果且不重复建单发分")
    void shouldReturnIdempotentResultOnDuplicateRequest() {
        SubscriptionPlan plan = buildDefaultPlan();
        LocalDateTime expireAt = LocalDateTime.now().plusDays(30);
        UserSubscription existingOrder = UserSubscription.builder()
                .id(702L)
                .subNo("SUB202612030001")
                .userId(100L)
                .planId(1L)
                .payAmount(new BigDecimal("19.90"))
                .payChannel("MOCK_ALIPAY")
                .payStatus("PAID")
                .status("ACTIVE")
                .startAt(LocalDateTime.now())
                .expireAt(expireAt)
                .paidAt(LocalDateTime.now())
                .createdAt(LocalDateTime.now())
                .build();
        PointsLedger existingLedger = PointsLedger.builder()
                .id(802L)
                .userId(100L)
                .pointsDelta(300)
                .balanceAfter(320)
                .bizType("SUBSCRIPTION")
                .bizId(702L)
                .idempotencyKey("SUB_GRANT:100:req-dup")
                .build();

        when(subscriptionPlanMapper.selectOne(any())).thenReturn(plan);
        when(pointsLedgerService.findByIdempotencyKeyForUser(100L, "SUB_GRANT:100:req-dup"))
                .thenReturn(existingLedger);
        when(userService.getUserMemberSnapshot(100L)).thenReturn(
                new UserMemberSnapshotVO(100L, "章小雨", "159****9998", "VIP", expireAt, 320)
        );
        when(userSubscriptionMapper.selectById(702L)).thenReturn(existingOrder);
        when(subscriptionPlanMapper.selectById(1L)).thenReturn(plan);

        CreateSubscriptionOrderDTO dto = new CreateSubscriptionOrderDTO(
                "MONTHLY_VIP_300",
                "MOCK_ALIPAY",
                true,
                "req-dup"
        );
        SubscriptionOrderResultVO result = subscriptionService.createOrder(100L, dto);

        assertThat(result.idempotentHit()).isTrue();
        assertThat(result.grantedPoints()).isEqualTo(300);
        assertThat(result.pointsBalance()).isEqualTo(320);
        verify(userSubscriptionMapper, never()).insert(any(UserSubscription.class));
        verify(pointsLedgerService, never()).grantPoints(any(), any(Integer.class), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("有效期内续订应在原到期时间基础上顺延 30 天")
    void shouldExtendExpireAtWhenAlreadyVip() {
        SubscriptionPlan plan = buildDefaultPlan();
        LocalDateTime currentExpireAt = LocalDateTime.now().plusDays(15);
        UserSubscription currentOrder = UserSubscription.builder()
                .id(703L)
                .userId(100L)
                .planId(1L)
                .payStatus("PAID")
                .status("ACTIVE")
                .expireAt(currentExpireAt)
                .build();

        when(subscriptionPlanMapper.selectOne(any())).thenReturn(plan);
        when(pointsLedgerService.findByIdempotencyKeyForUser(100L, "SUB_GRANT:100:req-renew")).thenReturn(null);
        when(userSubscriptionMapper.selectOne(any())).thenReturn(currentOrder);
        doAnswer(invocation -> {
            UserSubscription sub = invocation.getArgument(0);
            sub.setId(704L);
            return 1;
        }).when(userSubscriptionMapper).insert(any(UserSubscription.class));
        when(pointsLedgerService.grantPoints(any(), eq(300), any(), any(), eq(704L), any(), any()))
                .thenReturn(new PointsGrantResultVO(803L, 300, 620, false));

        SubscriptionOrderResultVO result = subscriptionService.createOrder(
                100L,
                new CreateSubscriptionOrderDTO("MONTHLY_VIP_300", "MOCK_BANK", true, "req-renew")
        );

        assertThat(result.subscription().startAt()).isEqualTo(currentExpireAt);
        assertThat(result.memberExpireAt()).isEqualTo(currentExpireAt.plusDays(30));
    }

    @Test
    @DisplayName("恢复购买核验存在有效订阅时应恢复 VIP 且不重复发分或扣费")
    void shouldRestoreVipWithoutChargingOrGrantingPoints() {
        LocalDateTime expireAt = LocalDateTime.now().plusDays(20);
        UserSubscription validOrder = UserSubscription.builder()
                .id(705L)
                .subNo("SUB202612030005")
                .userId(100L)
                .planId(1L)
                .payAmount(new BigDecimal("19.90"))
                .payChannel("MOCK_WECHAT")
                .payStatus("PAID")
                .status("ACTIVE")
                .startAt(LocalDateTime.now().minusDays(10))
                .expireAt(expireAt)
                .paidAt(LocalDateTime.now().minusDays(10))
                .createdAt(LocalDateTime.now().minusDays(10))
                .build();

        when(userService.getUserMemberSnapshot(100L)).thenReturn(
                new UserMemberSnapshotVO(100L, "章小雨", "159****9998", "FREE", null, 280)
        );
        when(userSubscriptionMapper.selectOne(any())).thenReturn(validOrder);
        when(subscriptionPlanMapper.selectList(any())).thenReturn(List.of(buildDefaultPlan()));

        RestoreSubscriptionResultVO result = subscriptionService.restoreSubscription(100L);

        assertThat(result.restored()).isTrue();
        assertThat(result.memberStatus()).isEqualTo("VIP");
        assertThat(result.pointsBalance()).isEqualTo(280);
        verify(userService).updateMemberStatus(100L, "VIP", expireAt);
        verify(pointsLedgerService, never()).grantPoints(any(), any(Integer.class), any(), any(), any(), any(), any());
        verify(userSubscriptionMapper, never()).insert(any(UserSubscription.class));
    }

    @Test
    @DisplayName("恢复购买核验无有效订单时应同步为 FREE 且提示未产生扣费")
    void shouldReturnNotRestoredWhenNoValidOrderExists() {
        when(userService.getUserMemberSnapshot(100L)).thenReturn(
                new UserMemberSnapshotVO(100L, "章小雨", "159****9998", "VIP", LocalDateTime.now().minusDays(1), 0)
        );
        when(userSubscriptionMapper.selectOne(any())).thenReturn(null);

        RestoreSubscriptionResultVO result = subscriptionService.restoreSubscription(100L);

        assertThat(result.restored()).isFalse();
        assertThat(result.memberStatus()).isEqualTo("FREE");
        verify(userService).updateMemberStatus(100L, "FREE", null);
    }

    @Test
    @DisplayName("取消连续订阅应更新生效中订单为 CANCELLED")
    void shouldCancelActiveSubscription() {
        LocalDateTime expireAt = LocalDateTime.now().plusDays(20);
        UserSubscription activeOrder = UserSubscription.builder()
                .id(706L)
                .subNo("SUB202612030006")
                .userId(100L)
                .planId(1L)
                .payAmount(new BigDecimal("19.90"))
                .payChannel("MOCK_WECHAT")
                .payStatus("PAID")
                .status("ACTIVE")
                .startAt(LocalDateTime.now().minusDays(10))
                .expireAt(expireAt)
                .paidAt(LocalDateTime.now().minusDays(10))
                .createdAt(LocalDateTime.now().minusDays(10))
                .build();

        when(userSubscriptionMapper.selectList(any())).thenReturn(List.of(activeOrder));
        when(userService.getUserMemberSnapshot(100L)).thenReturn(
                new UserMemberSnapshotVO(100L, "章小雨", "159****9998", "VIP", expireAt, 300)
        );
        when(subscriptionPlanMapper.selectList(any())).thenReturn(List.of(buildDefaultPlan()));
        when(userSubscriptionMapper.selectOne(any())).thenReturn(null, activeOrder);

        SubscriptionOverviewVO overview = subscriptionService.cancelSubscription(100L);

        assertThat(activeOrder.getStatus()).isEqualTo("CANCELLED");
        verify(userSubscriptionMapper).updateById(activeOrder);
        assertThat(overview.activeSubscription().status()).isEqualTo("CANCELLED");
    }

    private SubscriptionPlan buildDefaultPlan() {
        return SubscriptionPlan.builder()
                .id(1L)
                .planCode("MONTHLY_VIP_300")
                .planName("连续包月会员")
                .priceAmount(new BigDecimal("19.90"))
                .durationDays(30)
                .monthlyPointsGrant(300)
                .autoRenew(1)
                .benefitsJson("[\"AI 智能问诊，不限次数咨询\",\"每月赠送 300 积分，专业医生一对一咨询\"]")
                .status("ENABLED")
                .build();
    }
}
