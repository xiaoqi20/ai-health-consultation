package com.aihealth.module.feedback.mapper;

import com.aihealth.module.feedback.entity.UserFeedback;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户意见反馈数据访问接口
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@Mapper
public interface UserFeedbackMapper extends BaseMapper<UserFeedback> {
}
