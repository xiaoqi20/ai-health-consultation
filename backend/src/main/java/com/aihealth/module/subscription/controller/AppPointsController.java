package com.aihealth.module.subscription.controller;

import com.aihealth.common.result.PageVO;
import com.aihealth.common.result.Result;
import com.aihealth.module.subscription.service.PointsLedgerService;
import com.aihealth.module.subscription.vo.PointsLedgerItemVO;
import com.aihealth.module.subscription.vo.PointsSummaryVO;
import com.aihealth.security.SecurityUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 患者端权威积分余额汇总与流水账本查询控制层
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@Tag(name = "App-积分账本")
@RestController
@RequestMapping("/api/app/points")
@RequiredArgsConstructor
public class AppPointsController {

    private final PointsLedgerService pointsLedgerService;

    /**
     * 查询当前登录用户的可用积分余额与收支汇总信息
     *
     * @return 积分汇总响应
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Operation(summary = "获取积分余额与汇总")
    @GetMapping("/summary")
    public Result<PointsSummaryVO> getSummary() {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(pointsLedgerService.getPointsSummary(currentUserId));
    }

    /**
     * 分页查询当前登录用户的积分变动流水明细
     *
     * @param direction 筛选方向或具体变动类型（ALL / GRANT / CONSUME）
     * @param page      当前页码（默认 1）
     * @param pageSize  每页条数（默认 20）
     * @return 积分流水明细分页响应
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Operation(summary = "分页查询积分流水明细")
    @GetMapping("/ledger")
    public Result<PageVO<PointsLedgerItemVO>> listLedger(
            @RequestParam(required = false) String direction,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer pageSize
    ) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(pointsLedgerService.listPointsLedger(currentUserId, direction, page, pageSize));
    }
}
