package com.aihealth.module.library.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 鉴权附件元数据实体（对应 health_file 表）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Data
@TableName("health_file")
public class HealthFile {

    /** 文件主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 文件上传者与所有者用户 ID */
    private Long userId;

    /** 所属健康资料 ID（上传尚未绑定资料前为 null） */
    private Long docId;

    /** 业务归属类型：HEALTH_DOC / CONSULT_TEMP / FEEDBACK / AVATAR */
    private String bizType;

    /** 通用业务记录 ID */
    private Long bizId;

    /** 原始文件名 */
    private String originalName;

    /** 磁盘相对存储路径（基于 uploads 目录，UUID 命名防穿越） */
    private String storageKey;

    /** 白名单扩展名：pdf / jpg / png */
    private String fileExt;

    /** 真实 MIME 类型 */
    private String mimeType;

    /** 文件大小（字节，上限 10MB） */
    private Long fileSize;

    /** 逻辑删除标记：0 未删 / 1 已删 */
    @TableLogic
    private Integer deleted;

    /** 上传时间 */
    private LocalDateTime createdAt;
}
