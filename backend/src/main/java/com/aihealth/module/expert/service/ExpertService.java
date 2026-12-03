package com.aihealth.module.expert.service;

import com.aihealth.common.result.PageVO;
import com.aihealth.module.expert.dto.CreateExpertOrderDTO;
import com.aihealth.module.expert.dto.SendExpertMessageDTO;
import com.aihealth.module.expert.vo.ExpertDetailVO;
import com.aihealth.module.expert.vo.ExpertFilterOptionsVO;
import com.aihealth.module.expert.vo.ExpertOrderDetailVO;
import com.aihealth.module.expert.vo.ExpertOrderVO;
import com.aihealth.module.expert.vo.ExpertSummaryVO;
import com.aihealth.module.expert.vo.SendExpertMessageResultVO;

/**
 * 在线专家查询与文字咨询业务服务接口
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
public interface ExpertService {

    /**
     * 获取在线专家列表页所需的省市、科室与排序筛选选项
     *
     * @return 筛选可选项视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    ExpertFilterOptionsVO getFilterOptions();

    /**
     * 按省市、科室、排序规则及关键词分页查询在线专家列表
     *
     * @param city       所在城市过滤（为空或“全国”表示不限）
     * @param department 所属科室过滤（为空或“全部科室”/“科室”表示不限）
     * @param sort       排序方式编码或中文标签
     * @param keyword    搜索关键词（匹配姓名、职称、科室、医院、城市、擅长领域）
     * @param page       当前页码（从 1 开始）
     * @param pageSize   每页条数
     * @return 专家分页视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    PageVO<ExpertSummaryVO> listExperts(
            String city,
            String department,
            String sort,
            String keyword,
            Integer page,
            Integer pageSize
    );

    /**
     * 获取指定专家的详情履历、当前用户可用积分余额与可恢复的进行中会话标识
     *
     * @param currentUserId 当前登录用户 ID
     * @param expertId      专家主键 ID
     * @return 专家详情视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    ExpertDetailVO getExpertDetail(Long currentUserId, Long expertId);

    /**
     * 校验积分确认状态与服务形式后，扣减积分并创建（或复用进行中的）专家文字咨询会话订单
     *
     * @param currentUserId 当前登录用户 ID
     * @param expertId      专家主键 ID
     * @param dto           创建咨询订单请求参数
     * @return 专家咨询会话订单视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    ExpertOrderVO createConsultOrder(Long currentUserId, Long expertId, CreateExpertOrderDTO dto);

    /**
     * 分页查询当前登录用户本人的专家咨询订单列表
     *
     * @param currentUserId 当前登录用户 ID
     * @param page          当前页码（从 1 开始）
     * @param pageSize      每页条数
     * @return 当前用户的咨询订单分页视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    PageVO<ExpertOrderVO> listMyOrders(Long currentUserId, Integer page, Integer pageSize);

    /**
     * 查询当前用户指定咨询订单的完整对话上下文（严格校验订单归属权）
     *
     * @param currentUserId 当前登录用户 ID
     * @param orderId       咨询订单主键 ID
     * @return 咨询订单与对话详情视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    ExpertOrderDetailVO getOrderDetail(Long currentUserId, Long orderId);

    /**
     * 在进行中的咨询订单内发送患者文字消息并生成合规模拟专家答复（严格校验订单归属权）
     *
     * @param currentUserId 当前登录用户 ID
     * @param orderId       咨询订单主键 ID
     * @param dto           消息发送请求参数
     * @return 患者消息与专家回复双端消息视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    SendExpertMessageResultVO sendMessage(Long currentUserId, Long orderId, SendExpertMessageDTO dto);

    /**
     * 主动结束当前用户进行中的专家咨询会话订单（严格校验订单归属权）
     *
     * @param currentUserId 当前登录用户 ID
     * @param orderId       咨询订单主键 ID
     * @return 结束后的最新咨询订单视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    ExpertOrderVO endOrder(Long currentUserId, Long orderId);
}
