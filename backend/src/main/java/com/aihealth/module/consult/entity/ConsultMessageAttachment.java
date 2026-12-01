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
 * AI 提问引用资料映射实体（对应 consult_message_attachment 表）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("consult_message_attachment")
public class ConsultMessageAttachment {

    /** 主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关联的用户提问消息 ID */
    private Long messageId;

    /** 患者用户 ID */
    private Long userId;

    /** 附件来源：LIBRARY_DOC 资料库 / UPLOAD_FILE 临时附件 */
    private String attachType;

    /** 关联健康资料 ID */
    private Long docId;

    /** 关联上传文件 ID */
    private Long fileId;

    /** 引用时的资料或文件名称快照 */
    private String snapshotTitle;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /**
     * 创建关联“健康资料库”记录的附件快照实体
     *
     * @param messageId     关联的用户提问消息 ID
     * @param userId        患者用户 ID
     * @param docId         健康资料 ID
     * @param snapshotTitle 资料名称快照
     * @param now           创建时间
     * @return 初始化完毕的附件快照实体
     * @author xiaoqi
     * @date 2026-12-01
     */
    public static ConsultMessageAttachment ofLibraryDoc(
            Long messageId,
            Long userId,
            Long docId,
            String snapshotTitle,
            LocalDateTime now
    ) {
        return ConsultMessageAttachment.builder()
                .messageId(messageId)
                .userId(userId)
                .attachType("LIBRARY_DOC")
                .docId(docId)
                .fileId(null)
                .snapshotTitle(snapshotTitle)
                .createdAt(now)
                .build();
    }

    /**
     * 创建关联“现场上传临时附件”的快照实体
     *
     * @param messageId     关联的用户提问消息 ID
     * @param userId        患者用户 ID
     * @param fileId        上传文件 ID
     * @param snapshotTitle 文件名称快照
     * @param now           创建时间
     * @return 初始化完毕的附件快照实体
     * @author xiaoqi
     * @date 2026-12-01
     */
    public static ConsultMessageAttachment ofUploadFile(
            Long messageId,
            Long userId,
            Long fileId,
            String snapshotTitle,
            LocalDateTime now
    ) {
        return ConsultMessageAttachment.builder()
                .messageId(messageId)
                .userId(userId)
                .attachType("UPLOAD_FILE")
                .docId(null)
                .fileId(fileId)
                .snapshotTitle(snapshotTitle)
                .createdAt(now)
                .build();
    }
}
