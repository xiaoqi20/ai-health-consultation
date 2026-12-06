package com.aihealth.module.expert.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.expert.dto.SaveHospitalDTO;
import com.aihealth.module.expert.entity.HospitalInfo;
import com.aihealth.module.expert.enums.HospitalStatus;
import com.aihealth.module.expert.mapper.HospitalInfoMapper;
import com.aihealth.module.expert.service.AdminHospitalService;
import com.aihealth.module.expert.vo.AdminHospitalVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 管理端附近医院运营服务实现
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Service
@RequiredArgsConstructor
public class AdminHospitalServiceImpl implements AdminHospitalService {

    private final HospitalInfoMapper hospitalInfoMapper;

    /**
     * 分页检索附近医院列表，支持关键词、城市与启停状态筛选
     *
     * @param keyword  可选关键词
     * @param city     可选城市
     * @param status   可选启停状态
     * @param pageNum  页码
     * @param pageSize 每页条数
     * @return 附近医院分页视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public PageVO<AdminHospitalVO> pageHospitals(
            String keyword,
            String city,
            String status,
            int pageNum,
            int pageSize
    ) {
        // 1、规范化分页参数并校验可选启停状态枚举
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(100, Math.max(1, pageSize));
        HospitalStatus statusEnum = status == null || status.isBlank() ? null : HospitalStatus.fromCode(status);
        String trimmedCity = trimToEmpty(city);
        String trimmedKeyword = trimToEmpty(keyword);

        // 2、组装条件查询与排序规则
        LambdaQueryWrapper<HospitalInfo> wrapper = new LambdaQueryWrapper<HospitalInfo>()
                .eq(statusEnum != null, HospitalInfo::getStatus, statusEnum == null ? null : statusEnum.name())
                .eq(!trimmedCity.isEmpty(), HospitalInfo::getCity, trimmedCity);

        if (!trimmedKeyword.isEmpty()) {
            wrapper.and(q -> q.like(HospitalInfo::getName, trimmedKeyword)
                    .or()
                    .like(HospitalInfo::getAddress, trimmedKeyword)
                    .or()
                    .like(HospitalInfo::getPhone, trimmedKeyword));
        }
        wrapper.orderByDesc(HospitalInfo::getUpdatedAt)
                .orderByDesc(HospitalInfo::getId);

        // 3、执行分页查询并映射为视图列表
        Page<HospitalInfo> pageResult = hospitalInfoMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<AdminHospitalVO> items = pageResult.getRecords().stream()
                .map(AdminHospitalVO::from)
                .toList();

        return new PageVO<>(items, pageResult.getTotal(), safePageNum, safePageSize);
    }

    /**
     * 新增附近医院信息
     *
     * @param dto 新增医院请求参数
     * @return 新建后的附近医院视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminHospitalVO createHospital(SaveHospitalDTO dto) {
        String bookingUrl = sanitizeBookingUrl(dto.getBookingUrl());
        HospitalStatus targetStatus = dto.getStatus() == null || dto.getStatus().isBlank()
                ? HospitalStatus.ENABLED
                : HospitalStatus.fromCode(dto.getStatus());

        LocalDateTime now = LocalDateTime.now();
        HospitalInfo entity = HospitalInfo.builder()
                .name(dto.getName().trim())
                .levelTag(trimToEmpty(dto.getLevelTag()))
                .province(dto.getProvince().trim())
                .city(dto.getCity().trim())
                .address(dto.getAddress().trim())
                .phone(trimToEmpty(dto.getPhone()))
                .businessHours(trimToEmpty(dto.getBusinessHours()))
                .latitude(dto.getLatitude())
                .longitude(dto.getLongitude())
                .bookingUrl(bookingUrl)
                .status(targetStatus.name())
                .createdAt(now)
                .updatedAt(now)
                .build();

        hospitalInfoMapper.insert(entity);
        return AdminHospitalVO.from(entity);
    }

    /**
     * 编辑附近医院信息
     *
     * @param id  医院主键 ID
     * @param dto 编辑医院请求参数
     * @return 更新后的附近医院视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminHospitalVO updateHospital(Long id, SaveHospitalDTO dto) {
        HospitalInfo existing = requireHospital(id);
        String bookingUrl = sanitizeBookingUrl(dto.getBookingUrl());
        String targetStatus = dto.getStatus() == null || dto.getStatus().isBlank()
                ? existing.getStatus()
                : HospitalStatus.fromCode(dto.getStatus()).name();

        existing.setName(dto.getName().trim());
        existing.setLevelTag(trimToEmpty(dto.getLevelTag()));
        existing.setProvince(dto.getProvince().trim());
        existing.setCity(dto.getCity().trim());
        existing.setAddress(dto.getAddress().trim());
        existing.setPhone(trimToEmpty(dto.getPhone()));
        existing.setBusinessHours(trimToEmpty(dto.getBusinessHours()));
        existing.setLatitude(dto.getLatitude());
        existing.setLongitude(dto.getLongitude());
        existing.setBookingUrl(bookingUrl);
        existing.setStatus(targetStatus);
        existing.setUpdatedAt(LocalDateTime.now());

        hospitalInfoMapper.updateById(existing);
        return AdminHospitalVO.from(existing);
    }

    /**
     * 切换附近医院启停状态
     *
     * @param id     医院主键 ID
     * @param status 目标启停状态
     * @return 更新后的附近医院视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminHospitalVO updateHospitalStatus(Long id, String status) {
        HospitalInfo existing = requireHospital(id);
        HospitalStatus targetStatus = HospitalStatus.fromCode(status);

        existing.setStatus(targetStatus.name());
        existing.setUpdatedAt(LocalDateTime.now());
        hospitalInfoMapper.updateById(existing);
        return AdminHospitalVO.from(existing);
    }

    /**
     * 删除指定附近医院记录
     *
     * @param id 医院主键 ID
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteHospital(Long id) {
        requireHospital(id);
        hospitalInfoMapper.deleteById(id);
    }

    /**
     * 校验附近医院记录是否存在
     *
     * @param id 医院主键 ID
     * @return 医院实体
     * @author xiaoqi
     * @date 2026-12-06
     */
    private HospitalInfo requireHospital(Long id) {
        HospitalInfo entity = hospitalInfoMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "未找到对应的医院信息记录");
        }
        return entity;
    }

    /**
     * 校验第三方预约挂号链接格式（非空时必须为 http 或 https 链接）
     *
     * @param rawBookingUrl 原始挂号链接
     * @return 清洗后的挂号链接
     * @author xiaoqi
     * @date 2026-12-06
     */
    private String sanitizeBookingUrl(String rawBookingUrl) {
        String trimmed = trimToEmpty(rawBookingUrl);
        if (trimmed.isEmpty()) {
            return "";
        }
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "挂号链接必须以 http:// 或 https:// 开头");
        }
        return trimmed;
    }

    /**
     * 将空字符串或空白文本统一裁剪为空串
     *
     * @param text 原始文本
     * @return 裁剪后的字符串
     * @author xiaoqi
     * @date 2026-12-06
     */
    private String trimToEmpty(String text) {
        return text == null ? "" : text.trim();
    }
}
