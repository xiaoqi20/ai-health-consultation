package com.aihealth.module.expert.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.auth.service.UserService;
import com.aihealth.module.expert.dto.CreateExpertOrderDTO;
import com.aihealth.module.expert.dto.SendExpertMessageDTO;
import com.aihealth.module.expert.entity.ExpertConsultMessage;
import com.aihealth.module.expert.entity.ExpertConsultOrder;
import com.aihealth.module.expert.entity.ExpertProfile;
import com.aihealth.module.expert.enums.ExpertMessageSender;
import com.aihealth.module.expert.enums.ExpertOrderStatus;
import com.aihealth.module.expert.enums.ExpertSortType;
import com.aihealth.module.expert.mapper.ExpertConsultMessageMapper;
import com.aihealth.module.expert.mapper.ExpertConsultOrderMapper;
import com.aihealth.module.expert.mapper.ExpertProfileMapper;
import com.aihealth.module.expert.service.ExpertService;
import com.aihealth.module.expert.vo.ExpertDetailVO;
import com.aihealth.module.expert.vo.ExpertFilterOptionsVO;
import com.aihealth.module.expert.vo.ExpertMessageVO;
import com.aihealth.module.expert.vo.ExpertOrderDetailVO;
import com.aihealth.module.expert.vo.ExpertOrderVO;
import com.aihealth.module.expert.vo.ExpertSummaryVO;
import com.aihealth.module.expert.vo.SendExpertMessageResultVO;
import com.aihealth.module.subscription.service.PointsLedgerService;
import com.aihealth.module.subscription.vo.PointsConsumeResultVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * 在线专家查询与文字咨询业务服务实现
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExpertServiceImpl implements ExpertService {

    /** 在线服务状态编码 */
    private static final String STATUS_ONLINE = "ONLINE";

    /** 禁用状态编码 */
    private static final String STATUS_DISABLED = "DISABLED";

    /** 默认文字咨询形式编码 */
    private static final String CONSULT_TYPE_TEXT = "TEXT";

    /** 语音咨询形式编码 */
    private static final String CONSULT_TYPE_VOICE = "VOICE";

    /** 视频咨询形式编码 */
    private static final String CONSULT_TYPE_VIDEO = "VIDEO";

    /** 消息文本类型 */
    private static final String MSG_TYPE_TEXT = "TEXT";

    /** 消息发送成功状态 */
    private static final String SEND_STATUS_SENT = "SENT";

    /** 订单号时间前缀格式 */
    private static final DateTimeFormatter ORDER_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    /** 全部城市筛选项 */
    private static final String ALL_CITY_OPTION = "全国";

    /** 全部科室筛选项 */
    private static final String ALL_DEPT_OPTION = "全部科室";

    /** 默认快捷咨询问题列表 */
    private static final List<String> DEFAULT_QUICK_QUESTIONS = List.of(
            "感冒发烧怎么办？",
            "高血压饮食建议",
            "糖尿病注意事项",
            "失眠如何改善？"
    );

    /** 默认科室菜单顺序 */
    private static final List<String> DEFAULT_DEPARTMENTS = List.of(
            "内科", "外科", "妇产科", "儿科", "皮肤科", "眼科", "口腔科", "中医科"
    );

    /** 急诊高危症状关键词集合 */
    private static final List<String> EMERGENCY_KEYWORDS = List.of(
            "胸痛", "胸闷", "呼吸困难", "喘不过气", "昏迷", "意识不清", "大出血", "抽搐", "偏瘫"
    );

    private final ExpertProfileMapper expertProfileMapper;
    private final ExpertConsultOrderMapper expertConsultOrderMapper;
    private final ExpertConsultMessageMapper expertConsultMessageMapper;
    private final PointsLedgerService pointsLedgerService;
    private final UserService userService;
    private final ObjectMapper objectMapper;

    /**
     * 汇总所有在线专家的城市、科室与排序选项供前端筛选栏渲染
     *
     * @return 筛选栏可选项视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    public ExpertFilterOptionsVO getFilterOptions() {
        // 1、查询所有在线中的专家资料
        List<ExpertProfile> experts = loadOnlineExperts();

        // 2、提取有序城市清单，首位固定为“全国”
        Set<String> citySet = new LinkedHashSet<>();
        citySet.add(ALL_CITY_OPTION);
        for (ExpertProfile expert : experts) {
            if (expert.getCity() != null && !expert.getCity().trim().isEmpty()) {
                citySet.add(expert.getCity().trim());
            }
        }

        // 3、提取有序科室清单，首位固定为“全部科室”
        Set<String> deptSet = new LinkedHashSet<>();
        deptSet.add(ALL_DEPT_OPTION);
        deptSet.addAll(DEFAULT_DEPARTMENTS);
        for (ExpertProfile expert : experts) {
            if (expert.getDepartment() != null && !expert.getDepartment().trim().isEmpty()) {
                deptSet.add(expert.getDepartment().trim());
            }
        }

        // 4、组装排序选项清单并返回
        List<ExpertFilterOptionsVO.SortOptionVO> sorts = List.of(
                new ExpertFilterOptionsVO.SortOptionVO(
                        ExpertSortType.COMPREHENSIVE.name(),
                        ExpertSortType.COMPREHENSIVE.getLabel()
                ),
                new ExpertFilterOptionsVO.SortOptionVO(
                        ExpertSortType.CONSULT_COUNT.name(),
                        ExpertSortType.CONSULT_COUNT.getLabel()
                ),
                new ExpertFilterOptionsVO.SortOptionVO(
                        ExpertSortType.RATING.name(),
                        ExpertSortType.RATING.getLabel()
                )
        );
        return new ExpertFilterOptionsVO(
                new ArrayList<>(citySet),
                new ArrayList<>(deptSet),
                sorts
        );
    }

    /**
     * 按省市、科室、排序规则及搜索关键词分页检索在线专家列表
     *
     * @param city       城市筛选条件
     * @param department 科室筛选条件
     * @param sort       排序规则编码或标签
     * @param keyword    搜索关键词
     * @param page       当前页码（从 1 开始）
     * @param pageSize   每页条数
     * @return 专家摘要分页视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    public PageVO<ExpertSummaryVO> listExperts(
            String city,
            String department,
            String sort,
            String keyword,
            Integer page,
            Integer pageSize
    ) {
        // 1、规范化筛选与分页参数
        int safePage = page == null || page < 1 ? 1 : page;
        int safePageSize = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, 50);
        String normalizedCity = normalizeFilter(city, Set.of(ALL_CITY_OPTION));
        String normalizedDept = normalizeFilter(department, Set.of(ALL_DEPT_OPTION, "科室"));
        String normalizedKeyword = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        ExpertSortType sortType = ExpertSortType.fromCode(sort);

        // 2、读取在线专家并按条件筛选
        List<ExpertProfile> matched = new ArrayList<>();
        for (ExpertProfile item : loadOnlineExperts()) {
            if (!normalizedCity.isEmpty() && !normalizedCity.equals(safeText(item.getCity()))) {
                continue;
            }
            if (!normalizedDept.isEmpty() && !normalizedDept.equals(safeText(item.getDepartment()))) {
                continue;
            }
            if (!normalizedKeyword.isEmpty() && !matchesKeyword(item, normalizedKeyword)) {
                continue;
            }
            matched.add(item);
        }

        // 3、根据排序策略重排结果（保证排序规则可解释且确定）
        matched.sort(buildExpertComparator(sortType));

        // 4、执行内存分页切片并转换为视图对象
        int total = matched.size();
        int fromIndex = Math.min((safePage - 1) * safePageSize, total);
        int toIndex = Math.min(fromIndex + safePageSize, total);
        List<ExpertSummaryVO> pageList = matched.subList(fromIndex, toIndex).stream()
                .map(this::toSummaryVO)
                .toList();
        return new PageVO<>(pageList, total, safePage, safePageSize);
    }

    /**
     * 查询指定专家详情、当前用户积分余额及可恢复的进行中会话
     *
     * @param currentUserId 当前登录用户 ID
     * @param expertId      专家主键 ID
     * @return 专家详情视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    public ExpertDetailVO getExpertDetail(Long currentUserId, Long expertId) {
        // 1、校验专家存在且未被停用
        ExpertProfile expert = requireAvailableExpert(expertId, false);

        // 2、查询当前登录用户的可用积分余额及可恢复会话
        int balance = userService.getPointsBalance(currentUserId);
        ExpertConsultOrder activeOrder = findActiveOrder(currentUserId, expertId);
        int textPoints = resolveTextConsultPoints(expert);

        // 3、组装服务规则与语音/视频未开放提示文案
        List<String> serviceRules = List.of(
                "当前仅开放线上图文文字咨询，确认发起后将扣减 " + textPoints + " 积分/次。",
                "专家回复仅供健康科普与就医分诊参考，不构成临床确诊或电子处方。",
                "对话开启后可随时继续追问或主动结束会话，历史记录支持随时回看。",
                "如出现剧烈胸痛、呼吸困难、意识障碍等急重症信号，请立即拨打 120 或前往医院急诊。"
        );
        String voiceVideoNotice = Boolean.TRUE.equals(toBooleanFlag(expert.getVoiceEnabled()))
                || Boolean.TRUE.equals(toBooleanFlag(expert.getVideoEnabled()))
                ? "当前支持按排班使用音视频沟通"
                : "语音/视频咨询将在服务商、排班与计费规则确认后开放，当前请使用线上文字咨询。";

        return new ExpertDetailVO(
                expert.getId(),
                safeText(expert.getName()),
                extractInitial(expert.getName()),
                safeText(expert.getAvatarUrl()),
                safeText(expert.getTitle()),
                safeText(expert.getDepartment()),
                safeText(expert.getHospitalName()),
                safeText(expert.getProvince()),
                safeText(expert.getCity()),
                safeRating(expert.getRating()),
                safeConsultCount(expert.getConsultCount()),
                formatConsultCountText(safeConsultCount(expert.getConsultCount())),
                parseSpecialtyTags(expert.getSpecialtyTagsJson()),
                safeText(expert.getBio()),
                textPoints,
                toBooleanFlag(expert.getVoiceEnabled()),
                toBooleanFlag(expert.getVideoEnabled()),
                safeText(expert.getStatus()),
                balance,
                activeOrder == null ? null : activeOrder.getId(),
                serviceRules,
                voiceVideoNotice
        );
    }

    /**
     * 校验确认标志、服务形式与积分余额后，扣分创建专家文字咨询会话订单
     *
     * @param currentUserId 当前登录用户 ID
     * @param expertId      专家主键 ID
     * @param dto           下单确认请求参数
     * @return 专家咨询会话订单视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ExpertOrderVO createConsultOrder(Long currentUserId, Long expertId, CreateExpertOrderDTO dto) {
        // 1、校验用户明确确认了积分消耗与服务规则
        if (!Boolean.TRUE.equals(dto.confirmConsume())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请先确认本次咨询消耗积分与服务规则");
        }

        // 2、校验专家在线状态与咨询服务形式
        ExpertProfile expert = requireAvailableExpert(expertId, true);
        String consultType = normalizeConsultType(dto.consultType(), expert);

        // 3、若当前用户与该专家已有进行中的咨询会话，直接复用返回而不重复扣分
        ExpertConsultOrder activeOrder = findActiveOrder(currentUserId, expertId);
        if (activeOrder != null) {
            int currentBalance = userService.getPointsBalance(currentUserId);
            return toOrderVO(activeOrder, expert, currentBalance);
        }

        // 4、执行权威积分账本幂等扣减；若积分不足直接抛出异常且不落库订单
        int pointsCost = resolveTextConsultPoints(expert);
        Long ledgerId = null;
        int balanceAfter;
        if (pointsCost > 0) {
            String idempotencyKey = "EXP_CONSULT:" + currentUserId + ":" + dto.clientRequestId().trim();
            PointsConsumeResultVO consumeResult = pointsLedgerService.consumePoints(
                    currentUserId,
                    pointsCost,
                    "EXPERT_CONSULT",
                    expertId,
                    idempotencyKey,
                    "发起在线专家文字咨询（" + safeText(expert.getName()) + "）"
            );
            ledgerId = consumeResult.ledgerId();
            balanceAfter = consumeResult.balanceAfter();
            if (Boolean.TRUE.equals(consumeResult.idempotentHit()) && ledgerId != null) {
                ExpertConsultOrder existingOrder = expertConsultOrderMapper.selectOne(
                        new LambdaQueryWrapper<ExpertConsultOrder>()
                                .eq(ExpertConsultOrder::getUserId, currentUserId)
                                .eq(ExpertConsultOrder::getLedgerId, ledgerId)
                                .last("LIMIT 1")
                );
                if (existingOrder != null) {
                    return toOrderVO(existingOrder, expert, balanceAfter);
                }
            }
        } else {
            balanceAfter = userService.getPointsBalance(currentUserId);
        }

        // 5、生成唯一咨询业务单号并落库会话订单，同步递增专家问诊量
        LocalDateTime now = LocalDateTime.now();
        ExpertConsultOrder order = ExpertConsultOrder.builder()
                .orderNo(generateOrderNo())
                .userId(currentUserId)
                .expertId(expertId)
                .consultType(consultType)
                .pointsCost(pointsCost)
                .ledgerId(ledgerId)
                .status(ExpertOrderStatus.ACTIVE.name())
                .startedAt(now)
                .createdAt(now)
                .updatedAt(now)
                .build();
        expertConsultOrderMapper.insert(order);
        expertProfileMapper.incrementConsultCount(expertId);

        // 6、初始化系统服务规则提示与专家开场欢迎语
        insertInitialMessages(order, expert, pointsCost, now);

        return toOrderVO(order, expert, balanceAfter);
    }

    /**
     * 分页查询当前登录用户本人的专家咨询订单列表
     *
     * @param currentUserId 当前登录用户 ID
     * @param page          当前页码（从 1 开始）
     * @param pageSize      每页条数
     * @return 咨询订单分页视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    public PageVO<ExpertOrderVO> listMyOrders(Long currentUserId, Integer page, Integer pageSize) {
        // 1、校验登录用户并查询全部本人订单（按开始时间倒序）
        if (currentUserId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        int safePage = page == null || page < 1 ? 1 : page;
        int safePageSize = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, 50);

        List<ExpertConsultOrder> allOrders = expertConsultOrderMapper.selectList(
                new LambdaQueryWrapper<ExpertConsultOrder>()
                        .eq(ExpertConsultOrder::getUserId, currentUserId)
                        .orderByDesc(ExpertConsultOrder::getCreatedAt)
                        .orderByDesc(ExpertConsultOrder::getId)
        );
        if (allOrders.isEmpty()) {
            return new PageVO<>(List.of(), 0, safePage, safePageSize);
        }

        // 2、执行分页切片并批量加载关联专家信息
        int total = allOrders.size();
        int fromIndex = Math.min((safePage - 1) * safePageSize, total);
        int toIndex = Math.min(fromIndex + safePageSize, total);
        List<ExpertConsultOrder> sliced = allOrders.subList(fromIndex, toIndex);
        Set<Long> expertIds = sliced.stream()
                .map(ExpertConsultOrder::getExpertId)
                .collect(Collectors.toSet());
        Map<Long, ExpertProfile> expertMap = expertProfileMapper.selectByIds(expertIds).stream()
                .collect(Collectors.toMap(ExpertProfile::getId, item -> item, (a, b) -> a));
        int balance = userService.getPointsBalance(currentUserId);

        List<ExpertOrderVO> voList = sliced.stream()
                .map(order -> toOrderVO(order, expertMap.get(order.getExpertId()), balance))
                .toList();
        return new PageVO<>(voList, total, safePage, safePageSize);
    }

    /**
     * 获取当前用户指定专家咨询会话的订单、专家资料与完整消息流
     *
     * @param currentUserId 当前登录用户 ID
     * @param orderId       咨询订单主键 ID
     * @return 会话完整上下文视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    public ExpertOrderDetailVO getOrderDetail(Long currentUserId, Long orderId) {
        // 1、查询订单并校验本人归属权限
        ExpertConsultOrder order = requireOwnedOrder(currentUserId, orderId);
        ExpertProfile expert = expertProfileMapper.selectById(order.getExpertId());
        if (expert == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "对应专家资料不存在");
        }

        // 2、按顺序加载该会话的全部消息记录与当前积分余额
        List<ExpertMessageVO> messages = expertConsultMessageMapper.selectList(
                new LambdaQueryWrapper<ExpertConsultMessage>()
                        .eq(ExpertConsultMessage::getOrderId, orderId)
                        .orderByAsc(ExpertConsultMessage::getId)
        ).stream().map(ExpertMessageVO::from).toList();
        int balance = userService.getPointsBalance(currentUserId);

        String serviceNotice = ExpertOrderStatus.ACTIVE.name().equals(order.getStatus())
                ? "本次文字咨询已消耗 " + safePointsCost(order.getPointsCost()) + " 积分，回复仅供健康参考，您可随时点击右上角结束咨询。"
                : "本次咨询已结束，当前处于历史记录回看模式；如需继续提问请前往专家详情重新发起咨询。";

        return new ExpertOrderDetailVO(
                toOrderVO(order, expert, balance),
                toSummaryVO(expert),
                messages,
                DEFAULT_QUICK_QUESTIONS,
                serviceNotice,
                balance
        );
    }

    /**
     * 在进行中的会话中发送患者消息并生成合规模拟专家答复
     *
     * @param currentUserId 当前登录用户 ID
     * @param orderId       咨询订单主键 ID
     * @param dto           消息正文请求参数
     * @return 患者消息与专家答复视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SendExpertMessageResultVO sendMessage(Long currentUserId, Long orderId, SendExpertMessageDTO dto) {
        // 1、校验订单归属与进行中状态
        ExpertConsultOrder order = requireOwnedOrder(currentUserId, orderId);
        if (!ExpertOrderStatus.ACTIVE.name().equals(order.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该咨询会话已结束，无法继续发送消息");
        }
        String trimmedContent = dto.content().trim();
        if (trimmedContent.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "咨询消息内容不能为空");
        }
        ExpertProfile expert = expertProfileMapper.selectById(order.getExpertId());

        // 2、落库患者消息
        LocalDateTime now = LocalDateTime.now();
        ExpertConsultMessage userMsg = ExpertConsultMessage.builder()
                .orderId(orderId)
                .senderRole(ExpertMessageSender.USER.name())
                .msgType(MSG_TYPE_TEXT)
                .content(trimmedContent)
                .sendStatus(SEND_STATUS_SENT)
                .createdAt(now)
                .build();
        expertConsultMessageMapper.insert(userMsg);

        // 3、根据患者描述与专家科室生成合规模拟专家答复并落库（不输出临床确诊或处方）
        String replyContent = buildCompliantExpertReply(expert, trimmedContent);
        ExpertConsultMessage expertMsg = ExpertConsultMessage.builder()
                .orderId(orderId)
                .senderRole(ExpertMessageSender.EXPERT.name())
                .msgType(MSG_TYPE_TEXT)
                .content(replyContent)
                .sendStatus(SEND_STATUS_SENT)
                .createdAt(now.plusSeconds(1))
                .build();
        expertConsultMessageMapper.insert(expertMsg);

        return new SendExpertMessageResultVO(
                ExpertMessageVO.from(userMsg),
                ExpertMessageVO.from(expertMsg)
        );
    }

    /**
     * 主动结束进行中的专家咨询会话
     *
     * @param currentUserId 当前登录用户 ID
     * @param orderId       咨询订单主键 ID
     * @return 更新后的订单视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ExpertOrderVO endOrder(Long currentUserId, Long orderId) {
        // 1、校验订单归属权
        ExpertConsultOrder order = requireOwnedOrder(currentUserId, orderId);
        ExpertProfile expert = expertProfileMapper.selectById(order.getExpertId());
        int balance = userService.getPointsBalance(currentUserId);

        // 2、若已非进行中状态，幂等返回当前订单视图
        if (!ExpertOrderStatus.ACTIVE.name().equals(order.getStatus())) {
            return toOrderVO(order, expert, balance);
        }

        // 3、更新订单为已结束并落库系统结束提示消息
        LocalDateTime now = LocalDateTime.now();
        order.setStatus(ExpertOrderStatus.COMPLETED.name());
        order.setEndedAt(now);
        order.setUpdatedAt(now);
        expertConsultOrderMapper.updateById(order);

        ExpertConsultMessage endNotice = ExpertConsultMessage.builder()
                .orderId(orderId)
                .senderRole(ExpertMessageSender.SYSTEM.name())
                .msgType(MSG_TYPE_TEXT)
                .content("您已结束本次在线文字咨询，对话记录已保存，可随时进入详情查看。")
                .sendStatus(SEND_STATUS_SENT)
                .createdAt(now)
                .build();
        expertConsultMessageMapper.insert(endNotice);

        return toOrderVO(order, expert, balance);
    }

    /**
     * 查询所有处于在线服务状态的专家实体
     *
     * @return 在线专家实体列表
     * @author xiaoqi
     * @date 2026-12-03
     */
    private List<ExpertProfile> loadOnlineExperts() {
        return expertProfileMapper.selectList(
                new LambdaQueryWrapper<ExpertProfile>()
                        .eq(ExpertProfile::getStatus, STATUS_ONLINE)
                        .orderByAsc(ExpertProfile::getId)
        );
    }

    /**
     * 校验专家存在性及可用状态
     *
     * @param expertId      专家主键 ID
     * @param requireOnline 是否要求专家必须处于在线状态
     * @return 校验通过的专家实体
     * @author xiaoqi
     * @date 2026-12-03
     */
    private ExpertProfile requireAvailableExpert(Long expertId, boolean requireOnline) {
        if (expertId == null || expertId <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "无效的专家标识");
        }
        ExpertProfile expert = expertProfileMapper.selectById(expertId);
        if (expert == null || STATUS_DISABLED.equalsIgnoreCase(expert.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该专家暂不可用或已下线");
        }
        if (requireOnline && !STATUS_ONLINE.equalsIgnoreCase(expert.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "当前专家暂不在线，请选择其他在线专家");
        }
        return expert;
    }

    /**
     * 校验咨询订单存在且属于当前登录用户
     *
     * @param currentUserId 当前登录用户 ID
     * @param orderId       咨询订单主键 ID
     * @return 归属于当前用户的咨询订单实体
     * @author xiaoqi
     * @date 2026-12-03
     */
    private ExpertConsultOrder requireOwnedOrder(Long currentUserId, Long orderId) {
        if (currentUserId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        if (orderId == null || orderId <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "无效的咨询订单标识");
        }
        ExpertConsultOrder order = expertConsultOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "咨询会话不存在");
        }
        if (!Objects.equals(order.getUserId(), currentUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问他人的专家咨询会话");
        }
        return order;
    }

    /**
     * 查询当前用户与指定专家之间是否已有进行中的咨询会话
     *
     * @param currentUserId 当前登录用户 ID
     * @param expertId      专家主键 ID
     * @return 进行中的咨询订单实体，不存在时返回 null
     * @author xiaoqi
     * @date 2026-12-03
     */
    private ExpertConsultOrder findActiveOrder(Long currentUserId, Long expertId) {
        if (currentUserId == null || expertId == null) {
            return null;
        }
        return expertConsultOrderMapper.selectOne(
                new LambdaQueryWrapper<ExpertConsultOrder>()
                        .eq(ExpertConsultOrder::getUserId, currentUserId)
                        .eq(ExpertConsultOrder::getExpertId, expertId)
                        .eq(ExpertConsultOrder::getStatus, ExpertOrderStatus.ACTIVE.name())
                        .orderByDesc(ExpertConsultOrder::getId)
                        .last("LIMIT 1")
        );
    }

    /**
     * 校验并规范化咨询形式；当前阶段若语音或视频未开放则明确拒绝
     *
     * @param rawConsultType 请求传入的咨询形式编码
     * @param expert         专家资料实体
     * @return 校验通过的咨询形式编码
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String normalizeConsultType(String rawConsultType, ExpertProfile expert) {
        String normalized = rawConsultType == null || rawConsultType.trim().isEmpty()
                ? CONSULT_TYPE_TEXT
                : rawConsultType.trim().toUpperCase(Locale.ROOT);
        if (CONSULT_TYPE_TEXT.equals(normalized)) {
            return CONSULT_TYPE_TEXT;
        }
        if (CONSULT_TYPE_VOICE.equals(normalized) || CONSULT_TYPE_VIDEO.equals(normalized)) {
            boolean enabled = CONSULT_TYPE_VOICE.equals(normalized)
                    ? Boolean.TRUE.equals(toBooleanFlag(expert.getVoiceEnabled()))
                    : Boolean.TRUE.equals(toBooleanFlag(expert.getVideoEnabled()));
            if (!enabled) {
                throw new BusinessException(
                        ErrorCode.BAD_REQUEST,
                        "语音/视频咨询将在服务商、排班与计费规则确认后开放，当前请使用线上文字咨询"
                );
            }
            return normalized;
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的专家咨询形式：" + normalized);
    }

    /**
     * 在新建会话后初始化系统规则说明与专家欢迎消息
     *
     * @param order      新建咨询订单实体
     * @param expert     专家资料实体
     * @param pointsCost 本次消耗积分数
     * @param now        当前时间
     * @author xiaoqi
     * @date 2026-12-03
     */
    private void insertInitialMessages(
            ExpertConsultOrder order,
            ExpertProfile expert,
            int pointsCost,
            LocalDateTime now
    ) {
        ExpertConsultMessage systemMsg = ExpertConsultMessage.builder()
                .orderId(order.getId())
                .senderRole(ExpertMessageSender.SYSTEM.name())
                .msgType(MSG_TYPE_TEXT)
                .content("服务说明：本次线上文字咨询已确认扣除 " + pointsCost
                        + " 积分，专家建议仅供健康参考，不作为临床诊断或处方依据。")
                .sendStatus(SEND_STATUS_SENT)
                .createdAt(now)
                .build();
        expertConsultMessageMapper.insert(systemMsg);

        String expertName = safeText(expert.getName());
        String dept = safeText(expert.getDepartment());
        ExpertConsultMessage welcomeMsg = ExpertConsultMessage.builder()
                .orderId(order.getId())
                .senderRole(ExpertMessageSender.EXPERT.name())
                .msgType(MSG_TYPE_TEXT)
                .content("您好！我是" + dept + "的" + expertName
                        + "医生。请尽量描述您的主要不适症状、持续时间以及近期检查或用药情况，我将为您提供健康评估参考与就诊建议。")
                .sendStatus(SEND_STATUS_SENT)
                .createdAt(now.plusSeconds(1))
                .build();
        expertConsultMessageMapper.insert(welcomeMsg);
    }

    /**
     * 生成合规的模拟专家文字回复（严禁输出临床确诊或处方结论）
     *
     * @param expert  专家资料实体
     * @param content 患者输入的咨询问题
     * @return 合规专家回复文本
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String buildCompliantExpertReply(ExpertProfile expert, String content) {
        String name = expert == null ? "在线" : safeText(expert.getName());
        String department = expert == null ? "相关科室" : safeText(expert.getDepartment());

        for (String emergencyWord : EMERGENCY_KEYWORDS) {
            if (content.contains(emergencyWord)) {
                return "您提到的“" + emergencyWord + "”属于需要高度警惕的症状信号。建议立即停止剧烈活动并尽快前往附近医院急诊科面诊评估，若症状持续加重请立即拨打 120 急救电话。线上咨询无法替代急诊急救处置，请务必优先线下就医。";
            }
        }

        if (content.contains("血压") || content.contains("头晕") || content.contains("头痛")) {
            return "感谢您的描述。结合" + department + "常见随访经验，建议您先在静坐休息 5 至 10 分钟后复测一次血压与心率，并记录近期波动趋势和伴随不适。注意保持清淡饮食与规律作息，避免突然起身或自行增减药物剂量。若多次监测明显偏高或伴随视物模糊、持续头晕，建议携带近期监测记录前往" + department + "门诊面诊评估。以上建议仅供健康参考，不构成诊断结论。";
        }
        if (content.contains("血糖") || content.contains("糖尿病") || content.contains("口渴")) {
            return "收到您的咨询。建议先整理近几天的空腹及餐后 2 小时血糖数值，关注饮食碳水比例及是否出现乏力、出汗或心慌等波动表现。在未由接诊医生面诊调整方案前，不建议自行更改降糖用药。如有持续高血糖或低血糖不适，建议预约内分泌或" + department + "线下就诊进一步检查。以上建议仅供健康参考。";
        }
        if (content.contains("发烧") || content.contains("发热") || content.contains("咳嗽") || content.contains("感冒")) {
            return "针对您提到的呼吸道或发热表现，建议先监测体温变化频率并注意少量多次补充温水、保持室内通风休息；不建议多种退热或复方感冒药叠加服用。若高热持续超过 3 天、伴随明显胸闷气短或精神萎靡，请及时前往发热门诊或" + department + "面诊排查。以上答复仅供健康参考，不能替代面诊。";
        }
        if (content.contains("失眠") || content.contains("睡不着") || content.contains("焦虑")) {
            return "长期睡眠不佳容易影响日间精力与血压波动。建议先从固定作息时间、睡前 1 小时减少电子屏幕刺激及避免晚间浓茶咖啡入手观察 1 至 2 周；如已伴随明显情绪低落或持续数周难以入睡，可前往医院睡眠门诊或" + department + "做系统评估。以上建议仅供健康参考。";
        }

        return "您好，我是" + name + "医生（" + department + "）。您的问题我已收到，为了给您更贴合的参考建议，您可以补充一下不适症状大约持续了多久、是否有诱因，以及目前是否有过敏史或正在服用的药物。如需明确排查病因或开具处方，建议携带近期检查资料前往线下正规医院" + department + "面诊。以上信息仅供健康参考。";
    }

    /**
     * 规范化列表筛选字段，遇到空值或“全部”占位选项时返回空字符串
     *
     * @param rawValue   原始筛选项文本
     * @param ignoreSet  视为不限条件的选项集合
     * @return 规范化后的过滤值
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String normalizeFilter(String rawValue, Set<String> ignoreSet) {
        if (rawValue == null) {
            return "";
        }
        String trimmed = rawValue.trim();
        return ignoreSet.contains(trimmed) ? "" : trimmed;
    }

    /**
     * 判断专家资料是否命中搜索关键词
     *
     * @param expert            专家实体
     * @param normalizedKeyword 小写化后的关键词
     * @return 是否命中搜索词
     * @author xiaoqi
     * @date 2026-12-03
     */
    private boolean matchesKeyword(ExpertProfile expert, String normalizedKeyword) {
        List<String> tags = parseSpecialtyTags(expert.getSpecialtyTagsJson());
        String combined = (safeText(expert.getName()) + " "
                + safeText(expert.getTitle()) + " "
                + safeText(expert.getDepartment()) + " "
                + safeText(expert.getHospitalName()) + " "
                + safeText(expert.getCity()) + " "
                + String.join(" ", tags)).toLowerCase(Locale.ROOT);
        return combined.contains(normalizedKeyword);
    }

    /**
     * 根据排序方式构造确定性的专家比较器
     *
     * @param sortType 排序枚举类型
     * @return 专家比较器
     * @author xiaoqi
     * @date 2026-12-03
     */
    private Comparator<ExpertProfile> buildExpertComparator(ExpertSortType sortType) {
        return switch (sortType) {
            case CONSULT_COUNT -> Comparator
                    .comparing((ExpertProfile item) -> safeConsultCount(item.getConsultCount()))
                    .reversed()
                    .thenComparing(item -> safeRating(item.getRating()), Comparator.reverseOrder())
                    .thenComparing(ExpertProfile::getId);
            case RATING -> Comparator
                    .comparing((ExpertProfile item) -> safeRating(item.getRating()))
                    .reversed()
                    .thenComparing(item -> safeConsultCount(item.getConsultCount()), Comparator.reverseOrder())
                    .thenComparing(ExpertProfile::getId);
            case COMPREHENSIVE -> Comparator
                    .comparing((ExpertProfile item) -> computeComprehensiveScore(item))
                    .reversed()
                    .thenComparing(ExpertProfile::getId);
        };
    }

    /**
     * 计算综合排序权重分（评分占比 70% + 归一化问诊量占比 30%）
     *
     * @param expert 专家实体
     * @return 综合得分
     * @author xiaoqi
     * @date 2026-12-03
     */
    private double computeComprehensiveScore(ExpertProfile expert) {
        double ratingScore = safeRating(expert.getRating()).doubleValue() * 20.0;
        double consultScore = Math.min(safeConsultCount(expert.getConsultCount()) / 50.0, 100.0);
        return ratingScore * 0.7 + consultScore * 0.3;
    }

    /**
     * 将专家实体转换为列表摘要视图
     *
     * @param expert 专家实体
     * @return 专家摘要视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    private ExpertSummaryVO toSummaryVO(ExpertProfile expert) {
        int count = safeConsultCount(expert.getConsultCount());
        return new ExpertSummaryVO(
                expert.getId(),
                safeText(expert.getName()),
                extractInitial(expert.getName()),
                safeText(expert.getAvatarUrl()),
                safeText(expert.getTitle()),
                safeText(expert.getDepartment()),
                safeText(expert.getHospitalName()),
                safeText(expert.getProvince()),
                safeText(expert.getCity()),
                safeRating(expert.getRating()),
                count,
                formatConsultCountText(count),
                parseSpecialtyTags(expert.getSpecialtyTagsJson()),
                resolveTextConsultPoints(expert),
                toBooleanFlag(expert.getVoiceEnabled()),
                toBooleanFlag(expert.getVideoEnabled()),
                safeText(expert.getStatus())
        );
    }

    /**
     * 将咨询订单与专家资料拼装为订单视图
     *
     * @param order   咨询订单实体
     * @param expert  专家实体（允许为空时返回占位文本）
     * @param balance 当前用户可用积分余额
     * @return 咨询订单视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    private ExpertOrderVO toOrderVO(ExpertConsultOrder order, ExpertProfile expert, int balance) {
        String expertName = expert == null ? "在线专家" : safeText(expert.getName());
        return new ExpertOrderVO(
                order.getId(),
                safeText(order.getOrderNo()),
                order.getExpertId(),
                expertName,
                extractInitial(expertName),
                expert == null ? "" : safeText(expert.getAvatarUrl()),
                expert == null ? "" : safeText(expert.getTitle()),
                expert == null ? "" : safeText(expert.getDepartment()),
                expert == null ? "" : safeText(expert.getHospitalName()),
                safeText(order.getConsultType()),
                safePointsCost(order.getPointsCost()),
                order.getLedgerId(),
                safeText(order.getStatus()),
                ExpertOrderStatus.resolveLabel(order.getStatus()),
                DateTimeUtil.formatDateTime(order.getStartedAt()),
                DateTimeUtil.formatDateTime(order.getEndedAt()),
                balance
        );
    }

    /**
     * 反序列化专家擅长领域标签 JSON 数组
     *
     * @param json 擅长领域 JSON 字符串
     * @return 标签文本列表
     * @author xiaoqi
     * @date 2026-12-03
     */
    private List<String> parseSpecialtyTags(String json) {
        if (json == null || json.trim().isEmpty()) {
            return List.of();
        }
        try {
            List<String> list = objectMapper.readValue(json, new TypeReference<>() {
            });
            return list == null ? List.of() : list.stream()
                    .filter(Objects::nonNull)
                    .map(String::trim)
                    .filter(text -> !text.isEmpty())
                    .toList();
        } catch (Exception ex) {
            log.warn("解析专家擅长领域标签失败: {}", ex.getMessage());
            return List.of();
        }
    }

    /**
     * 生成唯一专家咨询业务单号
     *
     * @return 业务单号字符串
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String generateOrderNo() {
        String timePart = LocalDateTime.now().format(ORDER_TIME_FORMATTER);
        int randomPart = ThreadLocalRandom.current().nextInt(1000, 10000);
        return "ECO" + timePart + randomPart;
    }

    /**
     * 解析安全的专家文字咨询积分单价
     *
     * @param expert 专家实体
     * @return 文字咨询积分单价
     * @author xiaoqi
     * @date 2026-12-03
     */
    private int resolveTextConsultPoints(ExpertProfile expert) {
        if (expert.getTextConsultPoints() == null || expert.getTextConsultPoints() < 0) {
            return 10;
        }
        return expert.getTextConsultPoints();
    }

    /**
     * 格式化累计问诊量为紧凑展示文本
     *
     * @param count 累计问诊量数值
     * @return 展示文本（如 2800+）
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String formatConsultCountText(int count) {
        if (count >= 1000) {
            return (count / 100) * 100 + "+";
        }
        return String.valueOf(count);
    }

    /**
     * 提取专家姓名的首字占位符
     *
     * @param name 专家姓名
     * @return 首字或默认占位字符
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String extractInitial(String name) {
        String trimmed = safeText(name);
        return trimmed.isEmpty() ? "医" : trimmed.substring(0, 1);
    }

    /**
     * 安全读取评分（缺省为 5.00）
     *
     * @param rating 评分数值
     * @return 安全评分数值
     * @author xiaoqi
     * @date 2026-12-03
     */
    private BigDecimal safeRating(BigDecimal rating) {
        return rating == null ? new BigDecimal("5.00") : rating;
    }

    /**
     * 安全读取问诊量
     *
     * @param consultCount 问诊量数值
     * @return 非负整数问诊量
     * @author xiaoqi
     * @date 2026-12-03
     */
    private int safeConsultCount(Integer consultCount) {
        return consultCount == null || consultCount < 0 ? 0 : consultCount;
    }

    /**
     * 安全读取消耗积分值
     *
     * @param pointsCost 积分数
     * @return 非负整数积分数
     * @author xiaoqi
     * @date 2026-12-03
     */
    private int safePointsCost(Integer pointsCost) {
        return pointsCost == null || pointsCost < 0 ? 0 : pointsCost;
    }

    /**
     * 将整型开关转为布尔标识
     *
     * @param flag 整型标志（1 为真）
     * @return 布尔开关状态
     * @author xiaoqi
     * @date 2026-12-03
     */
    private Boolean toBooleanFlag(Integer flag) {
        return flag != null && flag == 1;
    }

    /**
     * 将空字符串或空白转换为安全非空文本
     *
     * @param value 原始文本
     * @return 去首尾空白后的文本
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String safeText(String value) {
        return value == null ? "" : value.trim();
    }
}
