package com.aihealth.module.subscription.vo;

import com.aihealth.module.subscription.entity.PointsLedger;
import java.time.LocalDateTime;

/**
 * 单条权威积分流水明细视图
 *
 * @param id              流水主键 ID
 * @param changeType      积分变动类型编码
 * @param changeTypeLabel 积分变动类型中文展示标签
 * @param pointsDelta     本次变动积分值（发放为正数，扣减为负数）
 * @param balanceAfter    本次变动后的结余积分
 * @param bizType         关联业务类型编码
 * @param bizId           关联业务记录主键 ID
 * @param remark          流水摘要说明
 * @param createdAt       流水发生时间
 * @author xiaoqi
 * @date 2026-12-03
 */
public record PointsLedgerItemVO(
        Long id,
        String changeType,
        String changeTypeLabel,
        Integer pointsDelta,
        Integer balanceAfter,
        String bizType,
        Long bizId,
        String remark,
        LocalDateTime createdAt
) {

    /**
     * 将积分流水实体转换为前端展示明细视图
     *
     * @param ledger 权威积分流水实体
     * @return 积分流水明细视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    public static PointsLedgerItemVO from(PointsLedger ledger) {
        return new PointsLedgerItemVO(
                ledger.getId(),
                ledger.getChangeType(),
                resolveChangeTypeLabel(ledger.getChangeType()),
                ledger.getPointsDelta() == null ? 0 : ledger.getPointsDelta(),
                ledger.getBalanceAfter() == null ? 0 : ledger.getBalanceAfter(),
                ledger.getBizType() == null ? "" : ledger.getBizType(),
                ledger.getBizId(),
                ledger.getRemark() == null ? "" : ledger.getRemark(),
                ledger.getCreatedAt()
        );
    }

    /**
     * 将积分变动类型编码映射为中文业务标签
     *
     * @param changeType 积分变动类型编码
     * @return 中文展示标签
     * @author xiaoqi
     * @date 2026-12-03
     */
    private static String resolveChangeTypeLabel(String changeType) {
        if (changeType == null) {
            return "积分变动";
        }
        return switch (changeType) {
            case "SUB_GRANT" -> "订阅赠送";
            case "EXPERT_CONSUME" -> "专家咨询消耗";
            case "EXPERT_REFUND" -> "咨询退回";
            case "ADMIN_ADJUST" -> "平台调整";
            case "EXPIRE" -> "积分过期";
            default -> "积分变动";
        };
    }
}
