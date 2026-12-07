package com.aihealth.module.auth.vo;

import java.util.List;

/**
 * 返回给前端的当前登录用户信息（手机号已做打码处理）
 *
 * @param userId        用户主键 ID
 * @param phoneMasked   打码后的手机号（如 138****8000）
 * @param nickname      用户昵称
 * @param avatarUrl     头像地址
 * @param memberStatus  会员状态（FREE / VIP）
 * @param pointsBalance 当前可用积分
 * @param libraryTags   个人健康资料库各分类的数量标签
 * @param hasPassword   是否已设置登录密码
 * @param wxBound       是否已绑定微信账号
 * @author xiaoqi
 * @date 2026-11-30
 */
public record UserProfileVO(
        Long userId,
        String phoneMasked,
        String nickname,
        String avatarUrl,
        String memberStatus,
        Integer pointsBalance,
        List<LibraryTagSummaryVO> libraryTags,
        boolean hasPassword,
        boolean wxBound
) {
    /**
     * 兼容旧版 7 参构造方法，默认未设密码且未绑定微信
     *
     * @param userId        用户主键 ID
     * @param phoneMasked   打码后的手机号
     * @param nickname      用户昵称
     * @param avatarUrl     头像地址
     * @param memberStatus  会员状态
     * @param pointsBalance 当前可用积分
     * @param libraryTags   个人健康资料库分类标签
     * @author xiaoqi
     * @date 2026-12-07
     */
    public UserProfileVO(
            Long userId,
            String phoneMasked,
            String nickname,
            String avatarUrl,
            String memberStatus,
            Integer pointsBalance,
            List<LibraryTagSummaryVO> libraryTags
    ) {
        this(userId, phoneMasked, nickname, avatarUrl, memberStatus, pointsBalance, libraryTags, false, false);
    }
}
