package com.aihealth.module.consult.client;

import java.util.List;

/**
 * 内部调用 Python ai-service (/internal/ai/consult) 的请求体
 *
 * @param userId           患者用户 ID（仅内部审计与日志关联，不含手机号/真实姓名）
 * @param sessionType      会话模式：GENERAL_QA / SYMPTOM_ANALYSIS / RECORD_ANALYSIS
 * @param question         本次提问正文
 * @param history          最近多轮对话历史摘要
 * @param profileSummary   已授权的脱敏健康档案摘要（未授权时为 null）
 * @param libraryDocs      用户显式选择关联的健康资料库元信息
 * @param uploadedFiles    用户本次上传的临时附件元信息
 * @author xiaoqi
 * @date 2026-12-01
 */
public record AiConsultGatewayRequest(
        Long userId,
        String sessionType,
        String question,
        List<HistoryItem> history,
        ProfileSummary profileSummary,
        List<DocContext> libraryDocs,
        List<FileContext> uploadedFiles
) {

    /** 最近对话历史条目 */
    public record HistoryItem(String role, String content) {
    }

    /**
     * 脱敏健康档案摘要（严禁传真实姓名、手机号等直接身份标识）
     *
     * @param gender          性别（有效生理性别文本）
     * @param bloodType       血型（有效血型文本）
     * @param heightCm        身高（厘米）
     * @param weightKg        体重（千克）
     * @param allergies       已知过敏史列表
     * @param chronicDiseases 慢性病史列表
     * @param familyHistories 家族病史列表
     * @author xiaoqi
     * @date 2026-12-01
     */
    public record ProfileSummary(
            String gender,
            String bloodType,
            String heightCm,
            String weightKg,
            List<String> allergies,
            List<String> chronicDiseases,
            List<String> familyHistories
    ) {

        /**
         * 判断脱敏档案是否包含至少一项有效非空健康信息（排除未填写占位值）
         *
         * @return true 表示存在有效档案内容，false 表示为空档案或仅含占位值
         * @author xiaoqi
         * @date 2026-12-07
         */
        public boolean hasMeaningfulContent() {
            return hasEffectiveMarkerText(gender)
                    || hasEffectiveMarkerText(bloodType)
                    || hasNonBlankText(heightCm)
                    || hasNonBlankText(weightKg)
                    || hasNonBlankItem(allergies)
                    || hasNonBlankItem(chronicDiseases)
                    || hasNonBlankItem(familyHistories);
        }

        /**
         * 判断基础分类文本是否非空且不属于未填写占位值
         *
         * @param value 待校验文本
         * @return true 表示有效文本
         * @author xiaoqi
         * @date 2026-12-07
         */
        private static boolean hasEffectiveMarkerText(String value) {
            if (!hasNonBlankText(value)) {
                return false;
            }
            String normalized = value.trim();
            return !"UNKNOWN".equalsIgnoreCase(normalized) && !"未知".equals(normalized);
        }

        /**
         * 判断字符串是否包含非空白字符
         *
         * @param value 待校验文本
         * @return true 表示非空且非纯空白
         * @author xiaoqi
         * @date 2026-12-07
         */
        private static boolean hasNonBlankText(String value) {
            return value != null && !value.isBlank();
        }

        /**
         * 判断字符串列表是否至少包含一条非空白记录
         *
         * @param items 字符串列表
         * @return true 表示至少存在一条有效记录
         * @author xiaoqi
         * @date 2026-12-07
         */
        private static boolean hasNonBlankItem(List<String> items) {
            return items != null && items.stream().anyMatch(ProfileSummary::hasNonBlankText);
        }
    }

    /**
     * 关联的健康资料库记录摘要（含已提取正文及附件受控本地路径）
     *
     * @param docId        资料主键 ID
     * @param title        资料标题
     * @param docTypeLabel 资料类型中文名称
     * @param visitDate    就诊或检查日期
     * @param remark       用户补充说明
     * @param ocrText      已提取的辅助参考文本
     * @param files        关联附件受控路径列表
     * @author xiaoqi
     * @date 2026-12-01
     */
    public record DocContext(
            Long docId,
            String title,
            String docTypeLabel,
            String visitDate,
            String remark,
            String ocrText,
            List<FileContext> files
    ) {

        /** 兼容仅传递元信息的旧五参构造器 */
        public DocContext(
                Long docId,
                String title,
                String docTypeLabel,
                String visitDate,
                String remark
        ) {
            this(docId, title, docTypeLabel, visitDate, remark, null, List.of());
        }
    }

    /**
     * 关联的附件摘要及本机受控绝对路径
     *
     * @param fileId   附件主键 ID
     * @param fileName 原始文件名
     * @param fileType 扩展名类型
     * @param filePath 本机受控目录下的规范化绝对路径
     * @param mimeType 真实媒体类型
     * @author xiaoqi
     * @date 2026-12-01
     */
    public record FileContext(
            Long fileId,
            String fileName,
            String fileType,
            String filePath,
            String mimeType
    ) {

        /** 兼容仅传递元信息的旧三参构造器 */
        public FileContext(Long fileId, String fileName, String fileType) {
            this(fileId, fileName, fileType, null, null);
        }
    }
}
