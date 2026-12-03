package com.aihealth.module.expert.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 在线专家资料实体
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("expert_profile")
public class ExpertProfile {

    /** 专家主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 专家姓名 */
    private String name;

    /** 专家头像地址 */
    private String avatarUrl;

    /** 专家职称 */
    private String title;

    /** 所属科室 */
    private String department;

    /** 执业医院名称 */
    private String hospitalName;

    /** 所在省份 */
    private String province;

    /** 所在城市 */
    private String city;

    /** 综合评分（0.00 至 5.00） */
    private BigDecimal rating;

    /** 累计问诊量 */
    private Integer consultCount;

    /** 擅长领域标签序列化文本 */
    private String specialtyTagsJson;

    /** 专家履历与个人简介 */
    private String bio;

    /** 文字咨询每次消耗积分数 */
    private Integer textConsultPoints;

    /** 是否开放语音咨询（1 开放 / 0 未开放） */
    private Integer voiceEnabled;

    /** 是否开放视频咨询（1 开放 / 0 未开放） */
    private Integer videoEnabled;

    /** 在线服务状态 */
    private String status;

    /** 逻辑删除标记 */
    @TableLogic
    private Integer deleted;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 最后更新时间 */
    private LocalDateTime updatedAt;
}
