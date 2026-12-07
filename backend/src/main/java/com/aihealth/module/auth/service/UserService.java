package com.aihealth.module.auth.service;

import com.aihealth.module.auth.dto.UpdatePasswordDTO;
import com.aihealth.module.auth.dto.UpdateUserProfileDTO;
import com.aihealth.module.auth.dto.WechatBindDTO;
import com.aihealth.module.auth.entity.SysUser;
import com.aihealth.module.auth.vo.SendSmsVO;
import com.aihealth.module.auth.vo.UserMemberSnapshotVO;
import com.aihealth.module.auth.vo.UserProfileVO;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Map;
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

    /**
     * 查询当前登录用户的可用积分余额
     *
     * @param currentUserId 当前登录用户 ID
     * @return 当前可用积分余额
     * @author xiaoqi
     * @date 2026-12-03
     */
    int getPointsBalance(Long currentUserId);

    /**
     * 原子扣减当前登录用户的可用积分余额并返回扣减后的最新余额
     *
     * @param currentUserId 当前登录用户 ID
     * @param points        本次扣减积分数（必须大于 0）
     * @return 扣减后的最新可用积分余额
     * @author xiaoqi
     * @date 2026-12-03
     */
    int deductPointsBalance(Long currentUserId, int points);

    /**
     * 原子增加当前登录用户的可用积分余额并返回增加后的最新余额
     *
     * @param currentUserId 当前登录用户 ID
     * @param points        本次增加积分数（必须大于 0）
     * @return 增加后的最新可用积分余额
     * @author xiaoqi
     * @date 2026-12-03
     */
    int addPointsBalance(Long currentUserId, int points);

    /**
     * 查询当前登录用户的会员状态、到期时间与可用积分快照
     *
     * @param currentUserId 当前登录用户 ID
     * @return 会员与积分快照视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    UserMemberSnapshotVO getUserMemberSnapshot(Long currentUserId);

    /**
     * 更新当前登录用户的会员状态与到期时间
     *
     * @param currentUserId  当前登录用户 ID
     * @param memberStatus   目标会员状态（FREE / VIP）
     * @param memberExpireAt 会员到期时间（可为空）
     * @author xiaoqi
     * @date 2026-12-03
     */
    void updateMemberStatus(Long currentUserId, String memberStatus, LocalDateTime memberExpireAt);

    /**
     * 按用户 ID 集合批量查询对应的脱敏手机号映射
     *
     * @param userIds 用户主键 ID 集合
     * @return 用户 ID 到脱敏手机号的映射
     * @author xiaoqi
     * @date 2026-12-06
     */
    Map<Long, String> getMaskedPhoneMapByIds(Collection<Long> userIds);

    /**
     * 为当前已登录用户发送设置或修改密码用的短信验证码（CHANGE_PASSWORD 场景）
     *
     * @param currentUserId 当前登录用户 ID
     * @param clientIp      客户端 IP 地址
     * @return 过期时间、冷却时间及本地调试验证码
     * @author xiaoqi
     * @date 2026-12-08
     */
    SendSmsVO sendChangePasswordSmsCode(Long currentUserId, String clientIp);

    /**
     * 设置或修改当前登录用户的登录密码，成功后立即吊销当前会话令牌
     *
     * @param currentUserId       当前登录用户 ID
     * @param dto                 设置或修改密码参数
     * @param authorizationHeader 当前请求携带的 Authorization 头
     * @author xiaoqi
     * @date 2026-12-07
     */
    void updateCurrentUserPassword(Long currentUserId, UpdatePasswordDTO dto, String authorizationHeader);

    /**
     * 为当前登录用户绑定微信账号
     *
     * @param currentUserId 当前登录用户 ID
     * @param dto           微信绑定凭证参数
     * @return 更新后的最新个人资料视图
     * @author xiaoqi
     * @date 2026-12-07
     */
    UserProfileVO bindCurrentUserWechat(Long currentUserId, WechatBindDTO dto);

    /**
     * 解绑当前登录用户的微信账号
     *
     * @param currentUserId 当前登录用户 ID
     * @return 更新后的最新个人资料视图
     * @author xiaoqi
     * @date 2026-12-07
     */
    UserProfileVO unbindCurrentUserWechat(Long currentUserId);
}
