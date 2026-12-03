package com.aihealth.module.auth.vo;

import java.time.LocalDateTime;

/**
 * 跨模块读取的用户会员与积分快照视图
 *
 * @param userId         用户主键 ID
 * @param nickname       用户昵称
 * @param phoneMasked    打码后的手机号（如 138****8000）
 * @param memberStatus   会员状态（FREE 免费用户 / VIP 会员）
 * @param memberExpireAt 当前会员到期时间（未开通或已无有效会员时为空）
 * @param pointsBalance  当前可用积分余额
 * @author xiaoqi
 * @date 2026-12-03
 */
public record UserMemberSnapshotVO(
        Long userId,
        String nickname,
        String phoneMasked,
        String memberStatus,
        LocalDateTime memberExpireAt,
        Integer pointsBalance
) {
}
