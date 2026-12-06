package com.aihealth.module.consult.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.consult.dto.SaveDailyTipDTO;
import com.aihealth.module.consult.entity.DailyHealthTip;
import com.aihealth.module.consult.enums.DailyTipStatus;
import com.aihealth.module.consult.enums.DailyTipType;
import com.aihealth.module.consult.mapper.DailyHealthTipMapper;
import com.aihealth.module.consult.service.AdminDailyTipService;
import com.aihealth.module.consult.vo.AdminDailyTipVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 管理端每日健康小常识与推荐提问业务实现
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Service
@RequiredArgsConstructor
public class AdminDailyTipServiceImpl implements AdminDailyTipService {

    /** 默认展示排序权重 */
    private static final int DEFAULT_SORT_ORDER = 0;

    private final DailyHealthTipMapper dailyHealthTipMapper;

    /**
     * 分页查询每日小常识与推荐提问列表
     *
     * @param keyword  可选关键词（匹配标题、正文或出处）
     * @param tipType  可选内容类型
     * @param status   可选启停状态
     * @param pageNum  当前页码
     * @param pageSize 每页条数
     * @return 运营内容分页结果
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public PageVO<AdminDailyTipVO> pageTips(
            String keyword,
            String tipType,
            String status,
            int pageNum,
            int pageSize
    ) {
        // 1、规范化分页参数并校验可选筛选枚举
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(100, Math.max(1, pageSize));

        String validTipType = (tipType != null && !tipType.isBlank())
                ? DailyTipType.fromCodeOrThrow(tipType).getCode()
                : null;
        String validStatus = (status != null && !status.isBlank())
                ? DailyTipStatus.fromCodeOrThrow(status).getCode()
                : null;

        // 2、构造分页查询条件，按排序权重升序与主键倒序排列
        LambdaQueryWrapper<DailyHealthTip> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String trimmedKeyword = keyword.trim();
            wrapper.and(q -> q.like(DailyHealthTip::getTitle, trimmedKeyword)
                    .or()
                    .like(DailyHealthTip::getContent, trimmedKeyword)
                    .or()
                    .like(DailyHealthTip::getSource, trimmedKeyword));
        }
        if (validTipType != null) {
            wrapper.eq(DailyHealthTip::getTipType, validTipType);
        }
        if (validStatus != null) {
            wrapper.eq(DailyHealthTip::getStatus, validStatus);
        }
        wrapper.orderByAsc(DailyHealthTip::getSortOrder)
                .orderByDesc(DailyHealthTip::getId);

        // 3、执行分页查询并映射为管理端视图列表
        Page<DailyHealthTip> page = dailyHealthTipMapper.selectPage(
                new Page<>(safePageNum, safePageSize),
                wrapper
        );
        List<AdminDailyTipVO> list = page.getRecords().stream()
                .map(AdminDailyTipVO::from)
                .toList();
        return new PageVO<>(list, page.getTotal(), page.getCurrent(), page.getSize());
    }

    /**
     * 新增每日小常识或推荐提问条目
     *
     * @param adminId 当前管理员 ID
     * @param dto     新增内容参数载荷
     * @return 新建后的运营内容视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public AdminDailyTipVO createTip(Long adminId, SaveDailyTipDTO dto) {
        // 1、校验内容类型、状态并规范化字段取值
        DailyTipType tipType = DailyTipType.fromCodeOrThrow(dto.getTipType());
        DailyTipStatus tipStatus = DailyTipStatus.fromCodeOrDefault(dto.getStatus(), DailyTipStatus.ENABLED);
        LocalDate normalizedPublishDate = resolvePublishDate(tipType, dto.getPublishDate());
        String normalizedSource = normalizeSource(dto.getSource());
        int normalizedSortOrder = dto.getSortOrder() == null ? DEFAULT_SORT_ORDER : dto.getSortOrder();

        // 2、组装持久化实体并写入数据库
        LocalDateTime now = LocalDateTime.now();
        DailyHealthTip entity = new DailyHealthTip();
        entity.setTipType(tipType.getCode());
        entity.setTitle(dto.getTitle().trim());
        entity.setContent(dto.getContent().trim());
        entity.setSource(normalizedSource);
        entity.setPublishDate(normalizedPublishDate);
        entity.setSortOrder(normalizedSortOrder);
        entity.setStatus(tipStatus.getCode());
        entity.setCreatedBy(adminId);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        dailyHealthTipMapper.insert(entity);
        return AdminDailyTipVO.from(entity);
    }

    /**
     * 编辑指定每日小常识或推荐提问（支持清空展示日期）
     *
     * @param adminId 当前管理员 ID
     * @param id      运营内容主键 ID
     * @param dto     编辑内容参数载荷
     * @return 更新后的运营内容视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public AdminDailyTipVO updateTip(Long adminId, Long id, SaveDailyTipDTO dto) {
        // 1、确认目标运营内容存在
        DailyHealthTip existing = requireTip(id);

        // 2、校验内容类型、状态并规范化展示日期与出处
        DailyTipType tipType = DailyTipType.fromCodeOrThrow(dto.getTipType());
        DailyTipStatus tipStatus = DailyTipStatus.fromCodeOrDefault(
                dto.getStatus(),
                DailyTipStatus.fromCodeOrThrow(existing.getStatus())
        );
        LocalDate normalizedPublishDate = resolvePublishDate(tipType, dto.getPublishDate());
        String normalizedSource = normalizeSource(dto.getSource());
        int normalizedSortOrder = dto.getSortOrder() == null ? DEFAULT_SORT_ORDER : dto.getSortOrder();
        String normalizedTitle = dto.getTitle().trim();
        String normalizedContent = dto.getContent().trim();
        LocalDateTime now = LocalDateTime.now();

        // 3、显式通过更新包装器写入可空展示日期，确保清空日期或切换类型时数据库同步置空
        dailyHealthTipMapper.update(
                null,
                new LambdaUpdateWrapper<DailyHealthTip>()
                        .eq(DailyHealthTip::getId, id)
                        .set(DailyHealthTip::getTipType, tipType.getCode())
                        .set(DailyHealthTip::getTitle, normalizedTitle)
                        .set(DailyHealthTip::getContent, normalizedContent)
                        .set(DailyHealthTip::getSource, normalizedSource)
                        .set(DailyHealthTip::getPublishDate, normalizedPublishDate)
                        .set(DailyHealthTip::getSortOrder, normalizedSortOrder)
                        .set(DailyHealthTip::getStatus, tipStatus.getCode())
                        .set(DailyHealthTip::getUpdatedAt, now)
        );

        // 4、同步最新字段到视图对象并返回
        existing.setTipType(tipType.getCode());
        existing.setTitle(normalizedTitle);
        existing.setContent(normalizedContent);
        existing.setSource(normalizedSource);
        existing.setPublishDate(normalizedPublishDate);
        existing.setSortOrder(normalizedSortOrder);
        existing.setStatus(tipStatus.getCode());
        existing.setUpdatedAt(now);
        return AdminDailyTipVO.from(existing);
    }

    /**
     * 切换指定运营内容条目的启停状态
     *
     * @param id     运营内容主键 ID
     * @param status 目标启停状态编码
     * @return 更新后的运营内容视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public AdminDailyTipVO updateStatus(Long id, String status) {
        // 1、确认目标条目存在并校验状态编码
        DailyHealthTip existing = requireTip(id);
        DailyTipStatus targetStatus = DailyTipStatus.fromCodeOrThrow(status);

        // 2、更新状态与更新时间
        LocalDateTime now = LocalDateTime.now();
        existing.setStatus(targetStatus.getCode());
        existing.setUpdatedAt(now);
        dailyHealthTipMapper.updateById(existing);
        return AdminDailyTipVO.from(existing);
    }

    /**
     * 删除指定每日小常识或推荐提问条目
     *
     * @param id 运营内容主键 ID
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public void deleteTip(Long id) {
        requireTip(id);
        dailyHealthTipMapper.deleteById(id);
    }

    /**
     * 根据主键查询运营内容条目，不存在时抛出未找到异常
     *
     * @param id 运营内容主键 ID
     * @return 运营内容持久化实体
     * @author xiaoqi
     * @date 2026-12-06
     */
    private DailyHealthTip requireTip(Long id) {
        DailyHealthTip entity = dailyHealthTipMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "运营内容条目不存在");
        }
        return entity;
    }

    /**
     * 根据内容类型解析展示日期（推荐提问不设置展示日期，统一返回 null）
     *
     * @param tipType     内容类型枚举
     * @param publishDate 传入的展示日期
     * @return 规范化后的展示日期
     * @author xiaoqi
     * @date 2026-12-06
     */
    private LocalDate resolvePublishDate(DailyTipType tipType, LocalDate publishDate) {
        return tipType == DailyTipType.QUICK_PROMPT ? null : publishDate;
    }

    /**
     * 规范化内容出处文本（空值统一转为空字符串）
     *
     * @param source 原始出处文本
     * @return 规范化后的出处文本
     * @author xiaoqi
     * @date 2026-12-06
     */
    private String normalizeSource(String source) {
        return source == null ? "" : source.trim();
    }
}
