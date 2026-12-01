package com.aihealth.module.auth.service;

import com.aihealth.module.auth.dto.UpdateUserProfileDTO;
import com.aihealth.module.auth.entity.SysUser;
import com.aihealth.module.auth.vo.UserProfileVO;
import org.springframework.web.multipart.MultipartFile;

/**
 * 患者端个人资料服务接口
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
public interface UserService {

    /**
     * 获取当前登录用户的个人资料
     *
     * @param currentUserId 当前登录用户 ID
     * @return 打码后的个人资料
     * @author xiaoqi
     * @date 2026-11-30
     */
    UserProfileVO getCurrentUserProfile(Long currentUserId);

    /**
     * 修改当前登录用户的昵称或头像
     *
     * @param currentUserId 当前登录用户 ID
     * @param dto           要修改的字段
     * @return 修改后的最新个人资料
     * @author xiaoqi
     * @date 2026-11-30
     */
    UserProfileVO updateCurrentUserProfile(Long currentUserId, UpdateUserProfileDTO dto);

    /**
     * 上传当前登录用户的头像到阿里云 OSS 并更新资料
     *
     * @param currentUserId 当前登录用户 ID
     * @param file          前端上传的头像图片文件
     * @return 更新头像后的最新个人资料
     * @author xiaoqi
     * @date 2026-12-01
     */
    UserProfileVO uploadCurrentUserAvatar(Long currentUserId, MultipartFile file);

    /**
     * 把数据库用户实体转成返回前端的安全视图（手机号自动打码）
     *
     * @param user 数据库用户实体
     * @return 前端展示用的个人资料
     * @author xiaoqi
     * @date 2026-11-30
     */
    UserProfileVO buildUserProfileVO(SysUser user);
}
