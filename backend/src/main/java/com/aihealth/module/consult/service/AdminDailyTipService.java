package com.aihealth.module.consult.service;

import com.aihealth.common.result.PageVO;
import com.aihealth.module.consult.dto.SaveDailyTipDTO;
import com.aihealth.module.consult.vo.AdminDailyTipVO;

/**
 * 管理端每日健康小常识与推荐提问业务接口
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
public interface AdminDailyTipService {

    /**
     * 分页查询每日小常识与推荐提问列表
     *
     * @param keyword  可选关键词（匹配标题、正文或出处）
     * @param tipType  可选内容类型（DAILY_TIP 或 QUICK_PROMPT）
     * @param status   可选启停状态（ENABLED 或 DISABLED）
     * @param pageNum  当前页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 运营内容分页结果
     * @author xiaoqi
     * @date 2026-12-06
     */
    PageVO<AdminDailyTipVO> pageTips(
            String keyword,
            String tipType,
            String status,
            int pageNum,
            int pageSize
    );

    /**
     * 新增每日小常识或推荐提问
     *
     * @param adminId 当前管理员 ID
     * @param dto     新增内容参数载荷
     * @return 新建后的运营内容视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    AdminDailyTipVO createTip(Long adminId, SaveDailyTipDTO dto);

    /**
     * 编辑指定每日小常识或推荐提问
     *
     * @param adminId 当前管理员 ID
     * @param id      运营内容主键 ID
     * @param dto     编辑内容参数载荷
     * @return 更新后的运营内容视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    AdminDailyTipVO updateTip(Long adminId, Long id, SaveDailyTipDTO dto);

    /**
     * 切换指定运营内容条目的启停状态
     *
     * @param id     运营内容主键 ID
     * @param status 目标启停状态（ENABLED 或 DISABLED）
     * @return 更新后的运营内容视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    AdminDailyTipVO updateStatus(Long id, String status);

    /**
     * 删除指定每日小常识或推荐提问条目
     *
     * @param id 运营内容主键 ID
     * @author xiaoqi
     * @date 2026-12-06
     */
    void deleteTip(Long id);
}
