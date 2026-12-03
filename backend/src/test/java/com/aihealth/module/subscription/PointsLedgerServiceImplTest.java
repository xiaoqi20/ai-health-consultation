package com.aihealth.module.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.auth.service.UserService;
import com.aihealth.module.auth.vo.UserMemberSnapshotVO;
import com.aihealth.module.subscription.entity.PointsLedger;
import com.aihealth.module.subscription.mapper.PointsLedgerMapper;
import com.aihealth.module.subscription.service.impl.PointsLedgerServiceImpl;
import com.aihealth.module.subscription.vo.PointsConsumeResultVO;
import com.aihealth.module.subscription.vo.PointsGrantResultVO;
import com.aihealth.module.subscription.vo.PointsLedgerItemVO;
import com.aihealth.module.subscription.vo.PointsSummaryVO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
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
 * 权威积分账本服务单元测试（覆盖正常扣减、幂等防重复扣分与余额不足拦截）
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@ExtendWith(MockitoExtension.class)
class PointsLedgerServiceImplTest {

    @Mock
    private PointsLedgerMapper pointsLedgerMapper;

    @Mock
    private UserService userService;

    private PointsLedgerServiceImpl pointsLedgerService;

    @BeforeAll
    static void initMyBatisPlusCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, PointsLedger.class);
    }

    @BeforeEach
    void setUp() {
        pointsLedgerService = new PointsLedgerServiceImpl(pointsLedgerMapper, userService);
    }

    @Test
    @DisplayName("首次扣减积分应调用原子扣分并写入权威账本流水")
    void shouldConsumePointsAndInsertLedger() {
        when(pointsLedgerMapper.selectOne(any())).thenReturn(null);
        when(userService.deductPointsBalance(100L, 10)).thenReturn(290);
        doAnswer(invocation -> {
            PointsLedger ledger = invocation.getArgument(0);
            ledger.setId(501L);
            return 1;
        }).when(pointsLedgerMapper).insert(any(PointsLedger.class));

        PointsConsumeResultVO result = pointsLedgerService.consumePoints(
                100L,
                10,
                "EXPERT_CONSULT",
                1L,
                "EXP_CONSULT:100:req-1",
                "发起在线专家文字咨询"
        );

        assertThat(result.ledgerId()).isEqualTo(501L);
        assertThat(result.pointsDelta()).isEqualTo(-10);
        assertThat(result.balanceAfter()).isEqualTo(290);
        assertThat(result.idempotentHit()).isFalse();
        verify(userService).deductPointsBalance(100L, 10);
        verify(pointsLedgerMapper).insert(any(PointsLedger.class));
    }

    @Test
    @DisplayName("重复提交相同幂等键时应直接命中原流水而不再扣分")
    void shouldReturnExistingLedgerWhenIdempotencyKeyHits() {
        PointsLedger existing = PointsLedger.builder()
                .id(502L)
                .userId(100L)
                .changeType("EXPERT_CONSUME")
                .pointsDelta(-10)
                .balanceAfter(290)
                .bizType("EXPERT_CONSULT")
                .bizId(1L)
                .idempotencyKey("EXP_CONSULT:100:req-dup")
                .createdAt(LocalDateTime.now())
                .build();
        when(pointsLedgerMapper.selectOne(any())).thenReturn(existing);

        PointsConsumeResultVO result = pointsLedgerService.consumePoints(
                100L,
                10,
                "EXPERT_CONSULT",
                1L,
                "EXP_CONSULT:100:req-dup",
                "重复请求"
        );

        assertThat(result.ledgerId()).isEqualTo(502L);
        assertThat(result.balanceAfter()).isEqualTo(290);
        assertThat(result.idempotentHit()).isTrue();
        verify(userService, never()).deductPointsBalance(any(), any(Integer.class));
        verify(pointsLedgerMapper, never()).insert(any(PointsLedger.class));
    }

    @Test
    @DisplayName("余额不足时应抛出业务异常且不写入账本流水")
    void shouldRejectWhenUserBalanceNotEnough() {
        when(pointsLedgerMapper.selectOne(any())).thenReturn(null);
        when(userService.deductPointsBalance(100L, 10))
                .thenThrow(new BusinessException(ErrorCode.BAD_REQUEST, "当前可用积分不足"));

        assertThatThrownBy(() -> pointsLedgerService.consumePoints(
                100L,
                10,
                "EXPERT_CONSULT",
                1L,
                "EXP_CONSULT:100:req-poor",
                "余额不足测试"
        ))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("积分不足");

        verify(pointsLedgerMapper, never()).insert(any(PointsLedger.class));
    }

    @Test
    @DisplayName("首次发放 300 积分应调用原子加分并写入正数流水")
    void shouldGrantPointsAndInsertLedger() {
        when(pointsLedgerMapper.selectOne(any())).thenReturn(null);
        when(userService.addPointsBalance(100L, 300)).thenReturn(310);
        doAnswer(invocation -> {
            PointsLedger ledger = invocation.getArgument(0);
            ledger.setId(601L);
            return 1;
        }).when(pointsLedgerMapper).insert(any(PointsLedger.class));

        PointsGrantResultVO result = pointsLedgerService.grantPoints(
                100L,
                300,
                "SUB_GRANT",
                "SUBSCRIPTION",
                12L,
                "SUB_GRANT:100:req-sub-1",
                "开通连续包月会员赠送 300 积分"
        );

        assertThat(result.ledgerId()).isEqualTo(601L);
        assertThat(result.pointsDelta()).isEqualTo(300);
        assertThat(result.balanceAfter()).isEqualTo(310);
        assertThat(result.idempotentHit()).isFalse();
        verify(userService).addPointsBalance(100L, 300);
        verify(pointsLedgerMapper).insert(any(PointsLedger.class));
    }

    @Test
    @DisplayName("重复触发相同发分幂等键时应命中既有流水而不重复加分")
    void shouldReturnExistingGrantLedgerWhenIdempotencyKeyHits() {
        PointsLedger existing = PointsLedger.builder()
                .id(602L)
                .userId(100L)
                .changeType("SUB_GRANT")
                .pointsDelta(300)
                .balanceAfter(310)
                .bizType("SUBSCRIPTION")
                .bizId(12L)
                .idempotencyKey("SUB_GRANT:100:req-sub-dup")
                .createdAt(LocalDateTime.now())
                .build();
        when(pointsLedgerMapper.selectOne(any())).thenReturn(existing);

        PointsGrantResultVO result = pointsLedgerService.grantPoints(
                100L,
                300,
                "SUB_GRANT",
                "SUBSCRIPTION",
                12L,
                "SUB_GRANT:100:req-sub-dup",
                "重复请求"
        );

        assertThat(result.ledgerId()).isEqualTo(602L);
        assertThat(result.pointsDelta()).isEqualTo(300);
        assertThat(result.balanceAfter()).isEqualTo(310);
        assertThat(result.idempotentHit()).isTrue();
        verify(userService, never()).addPointsBalance(any(), any(Integer.class));
        verify(pointsLedgerMapper, never()).insert(any(PointsLedger.class));
    }

    @Test
    @DisplayName("积分汇总应统计累计发放与消耗并保持 300 积分月赠标准")
    void shouldSummarizePointsCorrectly() {
        LocalDateTime expireAt = LocalDateTime.now().plusDays(25);
        when(userService.getUserMemberSnapshot(100L)).thenReturn(new UserMemberSnapshotVO(
                100L,
                "章小雨",
                "159****9998",
                "VIP",
                expireAt,
                290
        ));
        when(pointsLedgerMapper.selectList(any())).thenReturn(List.of(
                PointsLedger.builder().id(1L).userId(100L).pointsDelta(300).build(),
                PointsLedger.builder().id(2L).userId(100L).pointsDelta(-10).build()
        ));

        PointsSummaryVO summary = pointsLedgerService.getPointsSummary(100L);

        assertThat(summary.pointsBalance()).isEqualTo(290);
        assertThat(summary.totalGranted()).isEqualTo(300);
        assertThat(summary.totalConsumed()).isEqualTo(10);
        assertThat(summary.memberStatus()).isEqualTo("VIP");
        assertThat(summary.monthlyGrantPoints()).isEqualTo(300);
    }

    @Test
    @DisplayName("分页查询积分流水明细应按顺序映射中文类型标签")
    void shouldListPointsLedgerWithPagination() {
        Page<PointsLedger> mockPage = new Page<>(1, 20);
        mockPage.setTotal(1L);
        mockPage.setRecords(List.of(
                PointsLedger.builder()
                        .id(10L)
                        .userId(100L)
                        .changeType("SUB_GRANT")
                        .pointsDelta(300)
                        .balanceAfter(300)
                        .bizType("SUBSCRIPTION")
                        .bizId(1L)
                        .remark("开通连续包月会员赠送 300 积分")
                        .createdAt(LocalDateTime.now())
                        .build()
        ));
        when(pointsLedgerMapper.selectPage(any(), any())).thenReturn(mockPage);

        PageVO<PointsLedgerItemVO> page = pointsLedgerService.listPointsLedger(100L, "GRANT", 1, 20);

        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.list()).hasSize(1);
        assertThat(page.list().get(0).changeTypeLabel()).isEqualTo("订阅赠送");
        assertThat(page.list().get(0).pointsDelta()).isEqualTo(300);
    }
}
