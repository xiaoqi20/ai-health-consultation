package com.aihealth.module.auth.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 用户同意协议记录实体（对应 user_agreement_log 表，只新增不修改，方便合规追溯）
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Data
@TableName("user_agreement_log")
public class UserAgreementLog {

    /** 主键 ID（自增） */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 患者用户 ID */
    private Long userId;

    /** 协议类型：TERMS 服务条款 / PRIVACY 隐私政策 / CHILDREN_PRIVACY 儿童信息保护 */
    private String agreementType;

    /** 当时勾选同意的协议版本号（如 v1.0） */
    private String agreementVersion;

    /** 勾选同意的时间 */
    private LocalDateTime agreedAt;

    /** 操作时的客户端 IP */
    private String clientIp;

    /** 记录入库时间 */
    private LocalDateTime createdAt;
}
