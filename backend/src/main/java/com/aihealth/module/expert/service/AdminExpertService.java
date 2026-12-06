package com.aihealth.module.expert.service;

import com.aihealth.common.result.PageVO;
import com.aihealth.module.expert.dto.SaveExpertDTO;
import com.aihealth.module.expert.vo.AdminExpertVO;

/**
 * 管理端在线专家运营服务接口
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
public interface AdminExpertService {

    /**
     * 分页查询在线专家列表
     *
     * @param keyword    可选关键词（姓名/医院/科室/简介）
     * @param department 可选科室名称
     * @param city       可选所在城市
     * @param status     可选接诊状态
     * @param pageNum    页码（从 1 开始）
     * @param pageSize   每页条数
     * @return 在线专家分页视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    PageVO<AdminExpertVO> pageExperts(
            String keyword,
            String department,
            String city,
            String status,
            int pageNum,
            int pageSize
    );

    /**
     * 查询指定在线专家详情
     *
     * @param id 专家主键 ID
     * @return 在线专家视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    AdminExpertVO getExpertDetail(Long id);

    /**
     * 新增在线专家资料
     *
     * @param dto 新增在线专家参数
     * @return 新建后的在线专家视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    AdminExpertVO createExpert(SaveExpertDTO dto);

    /**
     * 编辑指定在线专家资料
     *
     * @param id  专家主键 ID
     * @param dto 编辑在线专家参数
     * @return 更新后的在线专家视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    AdminExpertVO updateExpert(Long id, SaveExpertDTO dto);

    /**
     * 切换在线专家接诊状态
     *
     * @param id     专家主键 ID
     * @param status 目标接诊状态（ONLINE / OFFLINE / DISABLED）
     * @return 更新后的在线专家视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    AdminExpertVO updateExpertStatus(Long id, String status);

    /**
     * 逻辑删除指定在线专家资料
     *
     * @param id 专家主键 ID
     * @author xiaoqi
     * @date 2026-12-06
     */
    void deleteExpert(Long id);
}
