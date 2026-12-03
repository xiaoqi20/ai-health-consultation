package com.aihealth.module.expert.controller;

import com.aihealth.common.result.PageVO;
import com.aihealth.common.result.Result;
import com.aihealth.module.expert.dto.CreateExpertOrderDTO;
import com.aihealth.module.expert.dto.SendExpertMessageDTO;
import com.aihealth.module.expert.service.ExpertService;
import com.aihealth.module.expert.vo.ExpertDetailVO;
import com.aihealth.module.expert.vo.ExpertFilterOptionsVO;
import com.aihealth.module.expert.vo.ExpertOrderDetailVO;
import com.aihealth.module.expert.vo.ExpertOrderVO;
import com.aihealth.module.expert.vo.ExpertSummaryVO;
import com.aihealth.module.expert.vo.SendExpertMessageResultVO;
import com.aihealth.security.SecurityUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 患者端在线专家筛选、详情查看与文字咨询控制层
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@Tag(name = "App-在线专家咨询")
@RestController
@RequestMapping("/api/app/experts")
@RequiredArgsConstructor
public class AppExpertController {

    private final ExpertService expertService;

    /**
     * 获取在线专家列表筛选栏的可选省市、科室及排序选项
     *
     * @return 筛选选项响应
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Operation(summary = "获取在线专家筛选可选项")
    @GetMapping("/filters")
    public Result<ExpertFilterOptionsVO> getFilterOptions() {
        return Result.ok(expertService.getFilterOptions());
    }

    /**
     * 按省市、科室、排序规则及搜索词分页检索在线专家列表
     *
     * @param city       所在城市筛选
     * @param department 所属科室筛选
     * @param sort       排序方式编码
     * @param keyword    搜索关键词
     * @param page       当前页码（默认 1）
     * @param pageSize   每页条数（默认 10）
     * @return 在线专家分页列表响应
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Operation(summary = "检索在线专家列表")
    @GetMapping
    public Result<PageVO<ExpertSummaryVO>> listExperts(
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer pageSize
    ) {
        return Result.ok(expertService.listExperts(city, department, sort, keyword, page, pageSize));
    }

    /**
     * 查询指定在线专家详情、当前用户积分余额及可恢复的进行中会话
     *
     * @param id 专家主键 ID
     * @return 在线专家详情响应
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Operation(summary = "获取在线专家详情")
    @GetMapping("/{id}")
    public Result<ExpertDetailVO> getExpertDetail(@PathVariable Long id) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(expertService.getExpertDetail(currentUserId, id));
    }

    /**
     * 确认积分消耗后创建或复用进行中的在线专家咨询会话订单
     *
     * @param id  专家主键 ID
     * @param dto 创建订单确认参数
     * @return 咨询会话订单响应
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Operation(summary = "确认积分并发起专家咨询")
    @PostMapping("/{id}/orders")
    public Result<ExpertOrderVO> createConsultOrder(
            @PathVariable Long id,
            @Valid @RequestBody CreateExpertOrderDTO dto
    ) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(expertService.createConsultOrder(currentUserId, id, dto));
    }

    /**
     * 分页查询当前登录用户的专家咨询历史订单
     *
     * @param page     当前页码（默认 1）
     * @param pageSize 每页条数（默认 10）
     * @return 我的专家咨询订单分页响应
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Operation(summary = "查询我的专家咨询订单列表")
    @GetMapping("/orders")
    public Result<PageVO<ExpertOrderVO>> listMyOrders(
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer pageSize
    ) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(expertService.listMyOrders(currentUserId, page, pageSize));
    }

    /**
     * 获取当前用户指定咨询订单的会话详情与消息列表
     *
     * @param orderId 咨询订单主键 ID
     * @return 咨询会话完整上下文响应
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Operation(summary = "获取专家咨询会话详情与消息流")
    @GetMapping("/orders/{orderId}")
    public Result<ExpertOrderDetailVO> getOrderDetail(@PathVariable Long orderId) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(expertService.getOrderDetail(currentUserId, orderId));
    }

    /**
     * 在指定专家咨询会话中发送文字提问并获取专家答复
     *
     * @param orderId 咨询订单主键 ID
     * @param dto     消息内容请求参数
     * @return 患者消息与专家回复回执响应
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Operation(summary = "发送专家咨询文字消息")
    @PostMapping("/orders/{orderId}/messages")
    public Result<SendExpertMessageResultVO> sendMessage(
            @PathVariable Long orderId,
            @Valid @RequestBody SendExpertMessageDTO dto
    ) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(expertService.sendMessage(currentUserId, orderId, dto));
    }

    /**
     * 主动结束当前用户进行中的专家咨询会话
     *
     * @param orderId 咨询订单主键 ID
     * @return 结束后的订单状态响应
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Operation(summary = "结束专家咨询会话")
    @PostMapping("/orders/{orderId}/end")
    public Result<ExpertOrderVO> endOrder(@PathVariable Long orderId) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(expertService.endOrder(currentUserId, orderId));
    }
}
