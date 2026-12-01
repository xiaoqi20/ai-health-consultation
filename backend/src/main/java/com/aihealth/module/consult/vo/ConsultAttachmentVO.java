package com.aihealth.module.consult.vo;

import com.aihealth.module.consult.entity.ConsultMessageAttachment;
import lombok.Builder;

/**
 * 单次提问关联的资料或上传附件快照视图
 *
 * @param attachType 来源类型：LIBRARY_DOC / UPLOAD_FILE
 * @param docId      健康资料库记录 ID
 * @param fileId     上传文件 ID
 * @param title      资料或文件名快照
 * @author xiaoqi
 * @date 2026-12-01
 */
@Builder
public record ConsultAttachmentVO(
        String attachType,
        Long docId,
        Long fileId,
        String title
) {

    /**
     * 从提问附件映射实体转换为前端视图
     *
     * @param att 提问附件映射实体
     * @return 附件快照视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    public static ConsultAttachmentVO from(ConsultMessageAttachment att) {
        if (att == null) {
            return null;
        }
        return ConsultAttachmentVO.builder()
                .attachType(att.getAttachType())
                .docId(att.getDocId())
                .fileId(att.getFileId())
                .title(att.getSnapshotTitle())
                .build();
    }
}
