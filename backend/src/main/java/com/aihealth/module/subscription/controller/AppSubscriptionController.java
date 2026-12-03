package com.aihealth.module.subscription.controller;

import com.aihealth.common.result.Result;
import com.aihealth.module.subscription.dto.CreateSubscriptionOrderDTO;
import com.aihealth.module.subscription.service.SubscriptionService;
import com.aihealth.module.subscription.vo.RestoreSubscriptionResultVO;
import com.aihealth.module.subscription.vo.SubscriptionOrderResultVO;
import com.aihealth.module.subscription.vo.SubscriptionOverviewVO;
import com.aihealth.module.subscription.vo.UserSubscriptionVO;
import com.aihealth.security.SecurityUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 患者端会员订阅开通、查询、取消与恢复购买控制层
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@Tag(name = "App-会员订阅")
@RestController
@RequestMapping("/api/app/subscription")
@RequiredArgsConstructor
public class AppSubscriptionController {

    private final SubscriptionService subscriptionService;

    /**
     * 获取当前登录用户的会员权益状态与可开通订阅方案总览
     *
     * @return 订阅总览响应
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Operation(summary = "获取订阅方案与会员状态总览")
    @GetMapping("/overview")
    public Result<SubscriptionOverviewVO> getOverview() {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(subscriptionService.getOverview(currentUserId));
    }

    /**
     * 模拟支付开通或续订连续包月会员，并幂等发放每月 300 积分
     *
     * @param dto 订阅下单参数
     * @return 订阅开通结果响应
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Operation(summary = "确认支付开通会员订阅")
    @PostMapping("/orders")
    public Result<SubscriptionOrderResultVO> createOrder(@Valid @RequestBody CreateSubscriptionOrderDTO dto) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(subscriptionService.createOrder(currentUserId, dto));
    }

    /**
     * 查询当前登录用户的历史订阅订单记录列表
     *
     * @return 历史订阅订单列表响应
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Operation(summary = "查询我的订阅订单记录")
    @GetMapping("/orders")
    public Result<List<UserSubscriptionVO>> listOrders() {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(subscriptionService.listOrders(currentUserId));
    }

    /**
     * 取消当前登录用户的连续自动订阅
     *
     * @return 更新后的订阅总览响应
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Operation(summary = "取消连续订阅")
    @PostMapping("/cancel")
    public Result<SubscriptionOverviewVO> cancelSubscription() {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(subscriptionService.cancelSubscription(currentUserId));
    }

    /**
     * 核验已支付记录并恢复有效会员状态（不产生扣费和重复发分）
     *
     * @return 恢复购买核验结果响应
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Operation(summary = "恢复购买核验")
    @PostMapping("/restore")
    public Result<RestoreSubscriptionResultVO> restoreSubscription() {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(subscriptionService.restoreSubscription(currentUserId));
    }
}
