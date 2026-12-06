package com.aihealth.module.expert.service;

import com.aihealth.common.result.PageVO;
import com.aihealth.module.expert.dto.SaveHospitalDTO;
import com.aihealth.module.expert.vo.AdminHospitalVO;

/**
 * 管理端附近医院运营服务接口
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
public interface AdminHospitalService {

    /**
     * 分页检索附近医院列表
     *
     * @param keyword  可选关键词（医院名称/地址/联系电话）
     * @param city     可选所在城市
     * @param status   可选启停状态
     * @param pageNum  页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 附近医院分页视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    PageVO<AdminHospitalVO> pageHospitals(
            String keyword,
            String city,
            String status,
            int pageNum,
            int pageSize
    );

    /**
     * 新增附近医院信息
     *
     * @param dto 新增医院请求参数
     * @return 新建后的医院视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    AdminHospitalVO createHospital(SaveHospitalDTO dto);

    /**
     * 编辑附近医院信息
     *
     * @param id  医院主键 ID
     * @param dto 编辑医院请求参数
     * @return 更新后的医院视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    AdminHospitalVO updateHospital(Long id, SaveHospitalDTO dto);

    /**
     * 切换附近医院启停状态
     *
     * @param id     医院主键 ID
     * @param status 目标启停状态（ENABLED / DISABLED）
     * @return 更新后的医院视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    AdminHospitalVO updateHospitalStatus(Long id, String status);

    /**
     * 删除指定附近医院记录
     *
     * @param id 医院主键 ID
     * @author xiaoqi
     * @date 2026-12-06
     */
    void deleteHospital(Long id);
}
