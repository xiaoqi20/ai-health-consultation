package com.aihealth.module.expert.vo;

/**
 * 发送专家咨询消息后的双端消息回执视图
 *
 * @param userMessage   患者本次发送并落库的消息视图
 * @param expertMessage 专家即时生成并落库的回复消息视图
 * @author xiaoqi
 * @date 2026-12-03
 */
public record SendExpertMessageResultVO(
        ExpertMessageVO userMessage,
        ExpertMessageVO expertMessage
) {
}
