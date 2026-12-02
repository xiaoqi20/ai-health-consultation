package com.aihealth.module.medication.service;

import com.aihealth.module.medication.dto.SaveMedicationPlanDTO;
import com.aihealth.module.medication.dto.UpdateMedicationReminderDTO;
import com.aihealth.module.medication.vo.BatchReminderUpdateVO;
import com.aihealth.module.medication.vo.MedicationListVO;
import com.aihealth.module.medication.vo.MedicationPlanVO;
import com.aihealth.module.medication.vo.MedicationRemindLogVO;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 患者端用药计划与提醒服务接口
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
public interface MedicationService {

    /**
     * 查询当前用户的用药计划列表与今日用药概览
     *
     * @param userId       当前登录患者 ID
     * @param statusFilter 列表筛选条件（ALL / ACTIVE / EXPIRED）
     * @return 用药列表聚合视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    MedicationListVO listPlans(Long userId, String statusFilter);

    /**
     * 查询当前用户单条用药计划详情
     *
     * @param userId 当前登录患者 ID
     * @param planId 用药计划 ID
     * @return 用药计划详情视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    MedicationPlanVO getPlanDetail(Long userId, Long planId);

    /**
     * 新增一条用药计划
     *
     * @param userId 当前登录患者 ID
     * @param dto    用药表单入参
     * @return 保存后的用药计划视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    MedicationPlanVO createPlan(Long userId, SaveMedicationPlanDTO dto);

    /**
     * 编辑本人已有用药计划
     *
     * @param userId 当前登录患者 ID
     * @param planId 用药计划 ID
     * @param dto    修改后的用药表单入参
     * @return 更新后的用药计划视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    MedicationPlanVO updatePlan(Long userId, Long planId, SaveMedicationPlanDTO dto);

    /**
     * 逻辑删除本人指定用药计划
     *
     * @param userId 当前登录患者 ID
     * @param planId 用药计划 ID
     * @author xiaoqi
     * @date 2026-12-02
     */
    void deletePlan(Long userId, Long planId);

    /**
     * 更新单条用药计划的提醒开关或微信订阅状态
     *
     * @param userId 当前登录患者 ID
     * @param planId 用药计划 ID
     * @param dto    提醒配置参数
     * @return 更新后的用药计划视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    MedicationPlanVO updateReminder(Long userId, Long planId, UpdateMedicationReminderDTO dto);

    /**
     * 批量更新当前用户全部有效用药计划的提醒设置
     *
     * @param userId 当前登录患者 ID
     * @param dto    批量提醒配置参数
     * @return 批量更新条数与最新列表
     * @author xiaoqi
     * @date 2026-12-02
     */
    BatchReminderUpdateVO batchUpdateReminder(Long userId, UpdateMedicationReminderDTO dto);

    /**
     * 查询当前用户近期用药提醒触发日志
     *
     * @param userId 当前登录患者 ID
     * @param limit  最多返回条数
     * @return 提醒触发日志列表
     * @author xiaoqi
     * @date 2026-12-02
     */
    List<MedicationRemindLogVO> listRemindLogs(Long userId, int limit);

    /**
     * 扫描到达提醒时间点的用药计划并幂等记录触发日志
     *
     * @param now 当前扫描时间
     * @return 本次新写入的提醒日志条数
     * @author xiaoqi
     * @date 2026-12-02
     */
    int scanAndDispatchDueReminders(LocalDateTime now);
}
