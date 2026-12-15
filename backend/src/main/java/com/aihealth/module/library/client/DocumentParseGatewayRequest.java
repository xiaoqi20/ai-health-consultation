package com.aihealth.module.library.client;

import java.util.List;

/**
 * 内部调用 AI 服务执行医疗文档多模态解析的请求模型
 *
 * @param userId       内部审计关联患者编号
 * @param docId        健康资料编号
 * @param title        健康资料标题
 * @param docTypeLabel 健康资料分类名称
 * @param visitDate    就诊或检查日期
 * @param files        待解析附件清单
 * @param maxVlmPages  允许调用视觉识别的最大页数预算
 * @author xiaoqi
 * @date 2026-12-15
 */
public record DocumentParseGatewayRequest(
        Long userId,
        Long docId,
        String title,
        String docTypeLabel,
        String visitDate,
        List<FileInput> files,
        Integer maxVlmPages
) {

    /**
     * 待解析的单个本地受控医疗附件描述
     *
     * @param fileId   附件主键编号
     * @param fileName 原始文件名
     * @param filePath 本机受控目录下的规范化绝对路径
     * @param mimeType 真实媒体类型
     * @param fileExt  扩展名（pdf / jpg / png）
     * @author xiaoqi
     * @date 2026-12-15
     */
    public record FileInput(
            Long fileId,
            String fileName,
            String filePath,
            String mimeType,
            String fileExt
    ) {
    }
}
