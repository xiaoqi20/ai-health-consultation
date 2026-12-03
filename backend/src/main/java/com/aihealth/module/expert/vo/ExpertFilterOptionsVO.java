package com.aihealth.module.expert.vo;

import java.util.List;

/**
 * 在线专家筛选栏可选项视图
 *
 * @param cities      可选省市列表（首位固定为“全国”）
 * @param departments 可选科室列表（首位固定为“全部科室”）
 * @param sorts       可选排序规则列表
 * @author xiaoqi
 * @date 2026-12-03
 */
public record ExpertFilterOptionsVO(
        List<String> cities,
        List<String> departments,
        List<SortOptionVO> sorts
) {

    /**
     * 排序选项条目视图
     *
     * @param code  排序规则编码
     * @param label 排序规则中文展示文案
     * @author xiaoqi
     * @date 2026-12-03
     */
    public record SortOptionVO(
            String code,
            String label
    ) {
    }
}
