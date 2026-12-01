package com.aihealth.module.library.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 健康资料库主记录实体（对应 health_doc 表）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Data
@TableName("health_doc")
public class HealthDoc {

    /** 资料主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 资料所有者用户 ID */
    private Long userId;

    /** 资料标题 */
    private String title;

    /** 资料类型：OUTPATIENT / INPATIENT / EXAM_REPORT / LAB_REPORT / PRESCRIPTION / OTHER */
    private String docType;

    /** 就诊或检查日期 */
    private LocalDate visitDate;

    /** 备注说明 */
    private String remark;

    /** 文档解析状态：NONE / PENDING / SUCCESS / FAILED */
    private String ocrStatus;

    /** 可选提取文本（仅辅助参考，非医疗确诊） */
    private String ocrText;

    /** 逻辑删除标记：0 未删 / 1 已删 */
    @TableLogic
    private Integer deleted;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
