package com.aihealth.module.dashboard.mapper;

import org.apache.ibatis.annotations.Select;

/**
 * 管理端工作台汇总统计的数据访问接口（只做跨业务域的只读计数，不承载业务写入）
 *
 * @author xiaoqi
 * @date 2026-12-04
 */
public interface DashboardStatMapper {

    /**
     * 统计注册用户总数（不含已删除）
     *
     * @return 注册用户总数
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Select("SELECT COUNT(*) FROM sys_user WHERE deleted = 0")
    long countUsers();

    /**
     * 统计 AI 问诊会话总数（不含已删除）
     *
     * @return 问诊会话总数
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Select("SELECT COUNT(*) FROM consult_session WHERE deleted = 0")
    long countConsultSessions();

    /**
     * 统计待处理用户反馈数
     *
     * @return 待处理反馈数
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Select("SELECT COUNT(*) FROM user_feedback WHERE status = 'PENDING'")
    long countPendingFeedbacks();

    /**
     * 统计已完成向量入库的知识文档数
     *
     * @return 已入库知识文档数
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Select("SELECT COUNT(*) FROM rag_knowledge_doc WHERE deleted = 0 AND index_status = 'INDEXED'")
    long countIndexedKnowledgeDocs();

    /**
     * 统计知识文档总数（不含已删除）
     *
     * @return 知识文档总数
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Select("SELECT COUNT(*) FROM rag_knowledge_doc WHERE deleted = 0")
    long countKnowledgeDocs();

    /**
     * 统计当前在线专家数
     *
     * @return 在线专家数
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Select("SELECT COUNT(*) FROM expert_profile WHERE deleted = 0 AND status = 'ONLINE'")
    long countOnlineExperts();

    /**
     * 统计启用中的附近医院数
     *
     * @return 启用医院数
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Select("SELECT COUNT(*) FROM hospital_info WHERE status = 'ENABLED'")
    long countEnabledHospitals();

    /**
     * 统计启用中的健康预警规则数
     *
     * @return 启用预警规则数
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Select("SELECT COUNT(*) FROM health_warning_rule WHERE status = 'ENABLED'")
    long countEnabledWarningRules();
}
