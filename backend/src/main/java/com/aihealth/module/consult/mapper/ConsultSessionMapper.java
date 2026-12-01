package com.aihealth.module.consult.mapper;

import com.aihealth.module.consult.entity.ConsultSession;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 问诊会话 Mapper 接口
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Mapper
public interface ConsultSessionMapper extends BaseMapper<ConsultSession> {
}
