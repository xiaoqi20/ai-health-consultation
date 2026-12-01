package com.aihealth.module.auth.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.oss.AliyunOssService;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.util.PhoneMaskUtil;
import com.aihealth.module.auth.dto.UpdateUserProfileDTO;
import com.aihealth.module.auth.entity.SysUser;
import com.aihealth.module.auth.mapper.SysUserMapper;
import com.aihealth.module.auth.service.UserService;
import com.aihealth.module.auth.vo.LibraryTagSummaryVO;
import com.aihealth.module.auth.vo.UserProfileVO;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 患者端个人资料服务实现
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Service
public class UserServiceImpl implements UserService {

    private static final String STATUS_DISABLED = "DISABLED";

    private final SysUserMapper sysUserMapper;
    private final AliyunOssService aliyunOssService;

    public UserServiceImpl(SysUserMapper sysUserMapper, AliyunOssService aliyunOssService) {
        this.sysUserMapper = sysUserMapper;
        this.aliyunOssService = aliyunOssService;
    }

    /**
     * 获取当前登录用户的个人资料
     *
     * @param currentUserId 当前登录用户 ID
     * @return 个人资料视图
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Override
    public UserProfileVO getCurrentUserProfile(Long currentUserId) {
        SysUser user = requireActiveUser(currentUserId);
        return buildUserProfileVO(user);
    }

    /**
     * 修改当前登录用户的昵称或头像地址
     *
     * @param currentUserId 当前登录用户 ID
     * @param dto           要更新的内容
     * @return 更新后的个人资料视图
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserProfileVO updateCurrentUserProfile(Long currentUserId, UpdateUserProfileDTO dto) {
        // 1、先查出当前用户并确认账号状态正常
        SysUser user = requireActiveUser(currentUserId);

        // 2、按需更新昵称（不能全是空格）和头像地址
        boolean changed = false;
        if (dto.nickname() != null) {
            String trimmedNickname = dto.nickname().trim();
            if (trimmedNickname.isEmpty()) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "昵称不能为空白字符");
            }
            user.setNickname(trimmedNickname);
            changed = true;
        }
        if (dto.avatarUrl() != null) {
            user.setAvatarUrl(dto.avatarUrl().trim());
            changed = true;
        }

        // 3、如果一个有效字段都没传，提示前端不能空提交
        if (!changed) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请至少提供需要更新的昵称或头像");
        }

        // 4、保存回数据库并返回最新的个人资料
        sysUserMapper.updateById(user);
        return buildUserProfileVO(user);
    }

    /**
     * 上传当前登录用户的头像图片到阿里云 OSS，并更新数据库里的头像地址
     *
     * @param currentUserId 当前登录用户 ID
     * @param file          前端传来的头像图片文件
     * @return 更新头像后的个人资料视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserProfileVO uploadCurrentUserAvatar(Long currentUserId, MultipartFile file) {
        // 1、先校验当前用户存在且账号状态正常
        SysUser user = requireActiveUser(currentUserId);

        // 2、校验图片格式并上传到阿里云 OSS，拿到可公开访问的图片地址
        String avatarUrl = aliyunOssService.uploadAvatar(currentUserId, file);

        // 3、把新头像地址写回数据库
        user.setAvatarUrl(avatarUrl);
        sysUserMapper.updateById(user);

        // 4、返回更新后的最新个人资料
        return buildUserProfileVO(user);
    }

    /**
     * 把数据库里的用户记录拼装成前端需要的资料对象（手机号做打码保护）
     *
     * @param user 数据库用户记录
     * @return 个人资料视图
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Override
    public UserProfileVO buildUserProfileVO(SysUser user) {
        // 健康资料库模块还没建，先给 4 个默认分类占位（数量都是 0），后面接上真实统计
        List<LibraryTagSummaryVO> defaultTags = List.of(
                new LibraryTagSummaryVO("OUTPATIENT", "门诊病历", 0L),
                new LibraryTagSummaryVO("INPATIENT", "住院病历", 0L),
                new LibraryTagSummaryVO("EXAM_REPORT", "检查报告", 0L),
                new LibraryTagSummaryVO("LAB_REPORT", "检验报告", 0L)
        );
        return new UserProfileVO(
                user.getId(),
                PhoneMaskUtil.mask(user.getPhone()),
                user.getNickname() == null ? "" : user.getNickname(),
                user.getAvatarUrl() == null ? "" : user.getAvatarUrl(),
                user.getMemberStatus() == null ? "FREE" : user.getMemberStatus(),
                user.getPointsBalance() == null ? 0 : user.getPointsBalance(),
                defaultTags
        );
    }

    /**
     * 按当前用户 ID 查库，确认账号存在且没有被禁用
     *
     * @param currentUserId 当前登录用户 ID
     * @return 正常状态的用户实体
     * @author xiaoqi
     * @date 2026-11-30
     */
    private SysUser requireActiveUser(Long currentUserId) {
        // 1、确认拿到了有效的用户 ID
        if (currentUserId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        // 2、按主键查数据库，不存在就说明登录态已经失效
        SysUser user = sysUserMapper.selectById(currentUserId);
        if (user == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "账户不存在或登录态已失效");
        }
        // 3、账号被禁用了就拒绝访问
        if (STATUS_DISABLED.equalsIgnoreCase(user.getStatus())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "当前账号已被禁用");
        }
        return user;
    }
}
