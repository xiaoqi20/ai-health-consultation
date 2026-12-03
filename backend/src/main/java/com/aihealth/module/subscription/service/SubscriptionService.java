package com.aihealth.module.subscription.service;

import com.aihealth.module.subscription.dto.CreateSubscriptionOrderDTO;
import com.aihealth.module.subscription.vo.RestoreSubscriptionResultVO;
import com.aihealth.module.subscription.vo.SubscriptionOrderResultVO;
import com.aihealth.module.subscription.vo.SubscriptionOverviewVO;
import com.aihealth.module.subscription.vo.UserSubscriptionVO;
import java.util.List;

/**
 * 会员订阅开通、续费、取消与恢复购买核验服务接口
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
public interface SubscriptionService {

    /**
     * 获取当前登录用户的会员权益与可开通订阅方案总览
     *
     * @param currentUserId 当前登录用户 ID
     * @return 订阅总览视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    SubscriptionOverviewVO getOverview(Long currentUserId);

    /**
     * 模拟支付开通或续订连续包月会员，并幂等发放每月赠送 300 积分
     *
     * @param currentUserId 当前登录用户 ID
     * @param dto           创建订阅订单请求参数
     * @return 订阅开通结果视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    SubscriptionOrderResultVO createOrder(Long currentUserId, CreateSubscriptionOrderDTO dto);

    /**
     * 查询当前登录用户的历史订阅订单列表
     *
     * @param currentUserId 当前登录用户 ID
     * @return 按创建时间倒序排列的订阅订单列表
     * @author xiaoqi
     * @date 2026-12-03
     */
    List<UserSubscriptionVO> listOrders(Long currentUserId);

    /**
     * 取消当前登录用户的连续自动订阅（不退还已发放或已消耗积分）
     *
     * @param currentUserId 当前登录用户 ID
     * @return 取消后的最新订阅总览视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    SubscriptionOverviewVO cancelSubscription(Long currentUserId);

    /**
     * 核验当前用户已支付记录并恢复有效会员状态（不产生任何扣费与重复发分）
     *
     * @param currentUserId 当前登录用户 ID
     * @return 恢复购买核验结果视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    RestoreSubscriptionResultVO restoreSubscription(Long currentUserId);
}
