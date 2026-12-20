package com.aihealth.module.consult.vo;

/**
 * 批量导入语音医疗热词结果视图对象
 *
 * @param created 新增的热词条数
 * @param updated 更新已有热词的条数
 * @param total   本次处理的热词总条数
 * @author xiaoqi
 * @date 2026-12-18
 */
public record VoiceHotwordImportVO(int created, int updated, int total) {
}
