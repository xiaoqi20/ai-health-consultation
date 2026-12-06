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
import com.aihealth.module.auth.vo.UserMemberSnapshotVO;
import com.aihealth.module.auth.vo.UserProfileVO;
import com.aihealth.module.library.service.HealthLibraryService;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    private final HealthLibraryService healthLibraryService;

    public UserServiceImpl(
            SysUserMapper sysUserMapper,
            AliyunOssService aliyunOssService,
            HealthLibraryService healthLibraryService
    ) {
        this.sysUserMapper = sysUserMapper;
        this.aliyunOssService = aliyunOssService;
        this.healthLibraryService = healthLibraryService;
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
     * 查询当前登录用户的可用积分余额
     *
     * @param currentUserId 当前登录用户 ID
     * @return 当前可用积分余额
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    public int getPointsBalance(Long currentUserId) {
        SysUser user = requireActiveUser(currentUserId);
        return user.getPointsBalance() == null ? 0 : user.getPointsBalance();
    }

    /**
     * 原子扣减当前登录用户的可用积分余额，并校验扣减结果防止超扣
     *
     * @param currentUserId 当前登录用户 ID
     * @param points        本次扣减积分数（必须大于 0）
     * @return 扣减后的最新可用积分余额
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deductPointsBalance(Long currentUserId, int points) {
        // 1、校验扣减积分数与当前账号状态
        if (points <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "扣减积分必须为正整数");
        }
        requireActiveUser(currentUserId);

        // 2、执行带余额下限检查的原子更新，防止并发超扣
        int affected = sysUserMapper.deductPointsBalance(currentUserId, points);
        if (affected == 0) {
            throw new BusinessException(
                    ErrorCode.BAD_REQUEST,
                    "当前可用积分不足，开通连续包月订阅每月赠送 300 积分"
            );
        }

        // 3、重新读取最新账户记录并返回最新积分结余
        SysUser latestUser = requireActiveUser(currentUserId);
        return latestUser.getPointsBalance() == null ? 0 : latestUser.getPointsBalance();
    }

    /**
     * 原子增加当前登录用户的可用积分余额，并返回更新后的最新结余
     *
     * @param currentUserId 当前登录用户 ID
     * @param points        本次增加积分数（必须大于 0）
     * @return 增加后的最新可用积分余额
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int addPointsBalance(Long currentUserId, int points) {
        // 1、校验增加积分数与当前账号有效性
        if (points <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "发放积分必须为正整数");
        }
        requireActiveUser(currentUserId);

        // 2、执行原子加分更新，防止并发累加丢失
        int affected = sysUserMapper.addPointsBalance(currentUserId, points);
        if (affected == 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "当前账号不可用，无法发放积分");
        }

        // 3、重新读取最新账户记录并返回最新积分结余
        SysUser latestUser = requireActiveUser(currentUserId);
        return latestUser.getPointsBalance() == null ? 0 : latestUser.getPointsBalance();
    }

    /**
     * 查询当前登录用户的会员状态、到期时间与可用积分快照
     *
     * @param currentUserId 当前登录用户 ID
     * @return 脱敏后的会员与积分快照视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    public UserMemberSnapshotVO getUserMemberSnapshot(Long currentUserId) {
        SysUser user = requireActiveUser(currentUserId);
        return new UserMemberSnapshotVO(
                user.getId(),
                user.getNickname() == null ? "" : user.getNickname(),
                PhoneMaskUtil.mask(user.getPhone()),
                user.getMemberStatus() == null ? "FREE" : user.getMemberStatus(),
                user.getMemberExpireAt(),
                user.getPointsBalance() == null ? 0 : user.getPointsBalance()
        );
    }

    /**
     * 更新当前登录用户的会员状态与到期时间
     *
     * @param currentUserId  当前登录用户 ID
     * @param memberStatus   目标会员状态（FREE / VIP）
     * @param memberExpireAt 会员到期时间（可为空）
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateMemberStatus(Long currentUserId, String memberStatus, LocalDateTime memberExpireAt) {
        // 1、确认当前账号存在且未禁用
        SysUser user = requireActiveUser(currentUserId);

        // 2、规范化会员状态编码并写回最新到期时间
        String normalizedStatus = "VIP".equalsIgnoreCase(memberStatus) ? "VIP" : "FREE";
        user.setMemberStatus(normalizedStatus);
        user.setMemberExpireAt(memberExpireAt);
        sysUserMapper.updateById(user);
    }

    /**
     * 按用户 ID 集合批量查询脱敏手机号映射，避免跨模块直接访问用户数据访问器
     *
     * @param userIds 用户主键 ID 集合
     * @return 用户 ID 到脱敏手机号的映射
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public Map<Long, String> getMaskedPhoneMapByIds(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<SysUser> users = sysUserMapper.selectBatchIds(userIds);
        if (users == null || users.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> result = new HashMap<>(users.size());
        for (SysUser user : users) {
            if (user.getId() != null) {
                result.put(user.getId(), PhoneMaskUtil.mask(user.getPhone()));
            }
        }
        return result;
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
        List<LibraryTagSummaryVO> tags = healthLibraryService.getUserLibraryTagSummary(user.getId());
        return new UserProfileVO(
                user.getId(),
                PhoneMaskUtil.mask(user.getPhone()),
                user.getNickname() == null ? "" : user.getNickname(),
                user.getAvatarUrl() == null ? "" : user.getAvatarUrl(),
                user.getMemberStatus() == null ? "FREE" : user.getMemberStatus(),
                user.getPointsBalance() == null ? 0 : user.getPointsBalance(),
                tags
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
