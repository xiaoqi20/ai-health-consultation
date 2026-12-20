package com.aihealth.module.consult.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 语音识别医疗热词持久化实体
 *
 * @author xiaoqi
 * @date 2026-12-18
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("ai_voice_hotword")
public class AiVoiceHotword {

    /** 热词主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 标准医学术语 */
    private String term;

    /** 常见误识变体词组 JSON 数组文本 */
    private String aliasesJson;

    /** 医学分类编码 */
    private String category;

    /** 云端热词权重（1~5） */
    private Integer weight;

    /** 启停状态编码 */
    private String status;

    /** 最近维护管理员 ID */
    private Long updatedBy;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
