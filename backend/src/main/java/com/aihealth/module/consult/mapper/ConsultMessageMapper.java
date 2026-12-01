package com.aihealth.module.consult.mapper;

import com.aihealth.module.consult.entity.ConsultMessage;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 问诊消息明细 Mapper 接口
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Mapper
public interface ConsultMessageMapper extends BaseMapper<ConsultMessage> {
}
