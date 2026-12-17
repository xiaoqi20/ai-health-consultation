package com.aihealth.module.consult.mapper;

import com.aihealth.module.consult.entity.ConsultAskRequest;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 文本问诊幂等请求记录 Mapper 接口
 *
 * @author xiaoqi
 * @date 2026-12-16
 */
@Mapper
public interface ConsultAskRequestMapper extends BaseMapper<ConsultAskRequest> {
}
