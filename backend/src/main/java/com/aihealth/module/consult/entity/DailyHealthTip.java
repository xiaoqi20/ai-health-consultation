package com.aihealth.module.consult.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 每日小常识与推荐提问实体（对应 daily_health_tip 表）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Data
@TableName("daily_health_tip")
public class DailyHealthTip {

    /** 主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 类型：DAILY_TIP 每日小常识 / QUICK_PROMPT 推荐提问 */
    private String tipType;

    /** 标题或推荐提问文案 */
    private String title;

    /** 常识正文内容 */
    private String content;

    /** 内容出处 */
    private String source;

    /** 指定展示日期 */
    private LocalDate publishDate;

    /** 展示排序（越小越靠前） */
    private Integer sortOrder;

    /** 状态：ENABLED 启用 / DISABLED 停用 */
    private String status;

    /** 维护管理员 ID */
    private Long createdBy;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
