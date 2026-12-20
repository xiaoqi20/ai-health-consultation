package com.aihealth.module.consult.vo;

import java.util.List;

/**
 * 仅供内网 AI 服务只读工具回调使用的脱敏上下文视图集合（不含手机号、身份证号或本地存储路径）
 *
 * @author xiaoqi
 * @date 2026-12-20
 */
public final class InternalAiContextVO {

    private InternalAiContextVO() {
    }

    /**
     * 患者近期体征与预警上下文
     *
     * @param authorized         是否已开启健康档案读取授权
     * @param unreadWarningCount 未读健康预警条数
     * @param metrics            近期有实测数据的指标快照（最多 6 项）
     * @param warnings           近期健康预警记录（最多 5 条）
     * @author xiaoqi
     * @date 2026-12-20
     */
    public record HealthMetricsContextVO(
            boolean authorized,
            int unreadWarningCount,
            List<MetricSnapshotItem> metrics,
            List<WarningSnapshotItem> warnings
    ) {
    }

    /**
     * 单项实测体征快照
     *
     * @param metricType   指标类型编码
     * @param metricLabel  指标中文名称
     * @param displayValue 格式化实测值
     * @param unit         计量单位
     * @param trendLabel   趋势可读文案
     * @param measuredAt   测量时间
     * @author xiaoqi
     * @date 2026-12-20
     */
    public record MetricSnapshotItem(
            String metricType,
            String metricLabel,
            String displayValue,
            String unit,
            String trendLabel,
            String measuredAt
    ) {
    }

    /**
     * 单条健康预警快照
     *
     * @param metricLabel    指标中文名称
     * @param riskLevelLabel 风险等级中文标签
     * @param title          预警标题
     * @param triggerValue   触发值文案
     * @param triggeredAt    触发时间
     * @author xiaoqi
     * @date 2026-12-20
     */
    public record WarningSnapshotItem(
            String metricLabel,
            String riskLevelLabel,
            String title,
            String triggerValue,
            String triggeredAt
    ) {
    }

    /**
     * 患者当前在服药物上下文
     *
     * @param authorized  是否已开启健康档案读取授权
     * @param activeCount 当前在服药物总数
     * @param items       当前在服药物摘要列表（最多 8 条）
     * @author xiaoqi
     * @date 2026-12-20
     */
    public record MedicationsContextVO(
            boolean authorized,
            long activeCount,
            List<MedicationItem> items
    ) {
    }

    /**
     * 单条在服药物摘要
     *
     * @param drugName  药品名称
     * @param dosage    单次剂量
     * @param startDate 开始日期
     * @param endDate   结束日期（为空表示长期）
     * @author xiaoqi
     * @date 2026-12-20
     */
    public record MedicationItem(
            String drugName,
            String dosage,
            String startDate,
            String endDate
    ) {
    }

    /**
     * 患者历史已解析健康资料上下文
     *
     * @param authorized 是否已开启健康档案读取授权
     * @param items      已解析资料摘要列表（最多 3 篇）
     * @author xiaoqi
     * @date 2026-12-20
     */
    public record HistoryDocsContextVO(
            boolean authorized,
            List<HistoryDocItem> items
    ) {
    }

    /**
     * 单篇历史已解析资料摘要
     *
     * @param docId        资料标识
     * @param title        资料标题
     * @param docTypeLabel 资料类型标签
     * @param visitDate    检查或就诊日期
     * @param summary      脱敏文本摘要（最多 300 字）
     * @author xiaoqi
     * @date 2026-12-20
     */
    public record HistoryDocItem(
            Long docId,
            String title,
            String docTypeLabel,
            String visitDate,
            String summary
    ) {
    }

    /**
     * 公共推荐专家与医院目录上下文
     *
     * @param experts   匹配专家列表（最多 3 位）
     * @param hospitals 匹配医院列表（最多 3 家）
     * @author xiaoqi
     * @date 2026-12-20
     */
    public record CareResourcesContextVO(
            List<ExpertItem> experts,
            List<HospitalItem> hospitals
    ) {
    }

    /**
     * 专家公开摘要
     *
     * @param id           专家标识
     * @param name         专家姓名
     * @param title        职称
     * @param department   所属科室
     * @param hospitalName 执业医院名称
     * @param city         所在城市
     * @author xiaoqi
     * @date 2026-12-20
     */
    public record ExpertItem(
            Long id,
            String name,
            String title,
            String department,
            String hospitalName,
            String city
    ) {
    }

    /**
     * 医院公开摘要
     *
     * @param id       医院标识
     * @param name     医院名称
     * @param levelTag 医院等级标签
     * @param city     所在城市
     * @param address  详细地址
     * @author xiaoqi
     * @date 2026-12-20
     */
    public record HospitalItem(
            Long id,
            String name,
            String levelTag,
            String city,
            String address
    ) {
    }
}
