package com.aihealth.module.device.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.device.dto.BindDeviceDTO;
import com.aihealth.module.device.dto.RenameDeviceDTO;
import com.aihealth.module.device.dto.SyncDeviceDTO;
import com.aihealth.module.device.dto.SyncMetricItemDTO;
import com.aihealth.module.device.dto.UpdateDeviceConnectionDTO;
import com.aihealth.module.device.entity.DeviceCatalog;
import com.aihealth.module.device.entity.UserDevice;
import com.aihealth.module.device.enums.DeviceCatalogStatus;
import com.aihealth.module.device.enums.DeviceCategory;
import com.aihealth.module.device.enums.DeviceConnectStatus;
import com.aihealth.module.device.enums.DeviceConnectionAction;
import com.aihealth.module.device.mapper.DeviceCatalogMapper;
import com.aihealth.module.device.mapper.UserDeviceMapper;
import com.aihealth.module.device.service.DeviceService;
import com.aihealth.module.device.vo.DeviceCatalogVO;
import com.aihealth.module.device.vo.DeviceSyncResultVO;
import com.aihealth.module.device.vo.UserDeviceVO;
import com.aihealth.module.health.dto.CreateHealthMetricDTO;
import com.aihealth.module.health.enums.HealthMetricType;
import com.aihealth.module.health.enums.MetricSourceType;
import com.aihealth.module.health.service.HealthDataService;
import com.aihealth.module.health.vo.CreateHealthMetricResultVO;
import com.aihealth.module.health.vo.HealthMetricRecordVO;
import com.aihealth.module.health.vo.HealthWarningVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * 智能监测设备业务实现（负责设备目录检索、权限拦截、模拟绑定同步与归属保护）
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeviceServiceImpl implements DeviceService {

    /** 推荐页签默认优先展示的兼容设备型号清单 */
    private static final List<String> RECOMMENDED_MODELS = List.of(
            "Xiaomi Smart Band 9 Pro",
            "Apple Watch SE",
            "欧姆龙 U32",
            "Apple Watch Series 8",
            "小米体重秤 2"
    );

    /** 单次设备实测同步允许上报的最大指标条数 */
    private static final int MAX_SYNC_METRIC_BATCH_SIZE = 20;

    /** “其他”分类页签对应的补充监测设备类别 */
    private static final Set<String> OTHER_CATEGORY_CODES = Set.of(
            DeviceCategory.GLUCOMETER.name(),
            DeviceCategory.OXIMETER.name()
    );

    /** 全部目录筛选标识 */
    private static final String CATEGORY_ALL = "ALL";

    /** 推荐目录筛选标识 */
    private static final String CATEGORY_RECOMMENDED = "RECOMMENDED";

    /** 其他设备筛选标识 */
    private static final String CATEGORY_OTHER = "OTHER";

    private final DeviceCatalogMapper deviceCatalogMapper;
    private final UserDeviceMapper userDeviceMapper;
    private final HealthDataService healthDataService;
    private final ObjectMapper objectMapper;

    /**
     * 按设备类别或关键字检索兼容设备目录，并附带当前用户的绑定态
     *
     * @param currentUserId 当前登录用户标识
     * @param category      筛选类别编码
     * @param keyword       搜索关键字
     * @return 兼容设备目录视图列表
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    public List<DeviceCatalogVO> listCatalog(Long currentUserId, String category, String keyword) {
        // 1、加载全部已启用的兼容设备目录
        List<DeviceCatalog> enabledCatalogs = deviceCatalogMapper.selectList(
                new LambdaQueryWrapper<DeviceCatalog>()
                        .eq(DeviceCatalog::getStatus, DeviceCatalogStatus.ENABLED.name())
                        .orderByAsc(DeviceCatalog::getId)
        );
        if (enabledCatalogs.isEmpty()) {
            return List.of();
        }

        // 2、解析当前筛选类别与关键词并过滤目录
        String normalizedCategory = category == null ? "" : category.trim().toUpperCase(Locale.ROOT);
        String normalizedKeyword = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        DeviceCategory exactCategory = resolveExactCategoryIfNeeded(normalizedCategory);

        List<DeviceCatalog> filtered = enabledCatalogs.stream()
                .filter(item -> matchesCategoryFilter(item, normalizedCategory, exactCategory, !normalizedKeyword.isEmpty()))
                .filter(item -> matchesKeyword(item, normalizedKeyword))
                .sorted(buildCatalogComparator(normalizedCategory))
                .toList();

        // 3、关联当前用户已绑定设备映射，组装目录视图
        Map<Long, UserDevice> boundDeviceMap = loadUserBoundDeviceMap(currentUserId);
        return filtered.stream()
                .map(item -> DeviceCatalogVO.from(
                        item,
                        parseSupportedMetrics(item.getSupportedMetricsJson()),
                        isRecommendedModel(item.getModelName()),
                        boundDeviceMap.get(item.getId())
                ))
                .toList();
    }

    /**
     * 获取当前登录用户已绑定的监测设备列表
     *
     * @param currentUserId 当前登录用户标识
     * @return 用户已绑定设备列表视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    public List<UserDeviceVO> listUserDevices(Long currentUserId) {
        List<UserDevice> devices = userDeviceMapper.selectList(
                new LambdaQueryWrapper<UserDevice>()
                        .eq(UserDevice::getUserId, currentUserId)
                        .orderByDesc(UserDevice::getUpdatedAt, UserDevice::getId)
        );
        if (devices.isEmpty()) {
            return List.of();
        }

        Map<Long, DeviceCatalog> catalogMap = loadCatalogMapByIds(
                devices.stream().map(UserDevice::getCatalogId).collect(Collectors.toSet())
        );

        return devices.stream()
                .map(device -> {
                    DeviceCatalog catalog = catalogMap.get(device.getCatalogId());
                    List<String> metrics = catalog == null
                            ? List.of()
                            : parseSupportedMetrics(catalog.getSupportedMetricsJson());
                    return UserDeviceVO.from(device, catalog, metrics);
                })
                .toList();
    }

    /**
     * 查询当前用户名下指定设备的详情
     *
     * @param currentUserId 当前登录用户标识
     * @param deviceId      用户设备主键标识
     * @return 用户设备详情视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    public UserDeviceVO getUserDeviceDetail(Long currentUserId, Long deviceId) {
        UserDevice device = requireOwnedDevice(currentUserId, deviceId);
        DeviceCatalog catalog = deviceCatalogMapper.selectById(device.getCatalogId());
        return buildUserDeviceVO(device, catalog);
    }

    /**
     * 绑定并尝试连接一款兼容智能监测设备
     *
     * @param currentUserId 当前登录用户标识
     * @param dto           绑定与授权参数
     * @return 绑定后的设备最新视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserDeviceVO bindDevice(Long currentUserId, BindDeviceDTO dto) {
        // 1、强制校验蓝牙与健康数据授权状态，拒绝授权时绝不宣称连接成功
        if (!Boolean.TRUE.equals(dto.permissionGranted())) {
            throw new BusinessException(
                    ErrorCode.BAD_REQUEST,
                    "未获得系统蓝牙与健康数据授权，无法建立设备连接"
            );
        }

        // 2、校验目标兼容设备目录存在且处于启用状态
        DeviceCatalog catalog = deviceCatalogMapper.selectById(dto.catalogId());
        if (catalog == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "未找到对应的兼容设备型号");
        }
        if (!DeviceCatalogStatus.ENABLED.name().equalsIgnoreCase(catalog.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该设备型号暂未开放连接支持");
        }

        // 3、整理设备显示名称、识别码与连接状态
        LocalDateTime now = LocalDateTime.now();
        String aliasName = resolveAliasName(dto.aliasName(), catalog.getModelName());
        String requestedSn = dto.deviceSn() == null ? "" : dto.deviceSn().trim();
        String targetStatus = Boolean.TRUE.equals(dto.simulateFailure())
                ? DeviceConnectStatus.FAILED.name()
                : DeviceConnectStatus.CONNECTED.name();

        // 4、检查当前用户是否已绑定同型号设备，跨端重连时同步刷新平台设备识别码避免产生重复卡片
        UserDevice existing = findExistingSameCatalogDevice(currentUserId, catalog.getId());
        if (existing != null) {
            if (dto.aliasName() != null && !dto.aliasName().isBlank()) {
                existing.setAliasName(aliasName);
            }
            if (!requestedSn.isEmpty()) {
                existing.setDeviceSn(requestedSn);
            }
            existing.setConnectStatus(targetStatus);
            existing.setUpdatedAt(now);
            userDeviceMapper.updateById(existing);
            return buildUserDeviceVO(existing, catalog);
        }

        // 5、创建新的用户设备绑定记录并持久化
        String deviceSn = requestedSn.isEmpty() ? generateSimulatedDeviceSn(catalog.getCategory()) : requestedSn;
        UserDevice created = UserDevice.create(
                currentUserId,
                catalog.getId(),
                deviceSn,
                aliasName,
                targetStatus,
                now
        );
        userDeviceMapper.insert(created);
        return buildUserDeviceVO(created, catalog);
    }

    /**
     * 修改当前用户已绑定设备的自定义显示名称
     *
     * @param currentUserId 当前登录用户标识
     * @param deviceId      用户设备主键标识
     * @param dto           重命名请求参数
     * @return 更新后的设备视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserDeviceVO renameDevice(Long currentUserId, Long deviceId, RenameDeviceDTO dto) {
        UserDevice device = requireOwnedDevice(currentUserId, deviceId);
        String trimmedName = dto.aliasName() == null ? "" : dto.aliasName().trim();
        if (trimmedName.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "设备名称不能为空");
        }
        if (trimmedName.length() > 30) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "设备名称不能超过 30 个字符");
        }

        device.setAliasName(trimmedName);
        device.setUpdatedAt(LocalDateTime.now());
        userDeviceMapper.updateById(device);

        DeviceCatalog catalog = deviceCatalogMapper.selectById(device.getCatalogId());
        return buildUserDeviceVO(device, catalog);
    }

    /**
     * 切换当前用户已绑定设备的连接状态（连接或断开）
     *
     * @param currentUserId 当前登录用户标识
     * @param deviceId      用户设备主键标识
     * @param dto           连接操作参数
     * @return 更新后的设备视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserDeviceVO updateConnection(Long currentUserId, Long deviceId, UpdateDeviceConnectionDTO dto) {
        UserDevice device = requireOwnedDevice(currentUserId, deviceId);
        DeviceConnectionAction action = DeviceConnectionAction.fromCode(dto.action());
        LocalDateTime now = LocalDateTime.now();

        if (action == DeviceConnectionAction.DISCONNECT) {
            device.setConnectStatus(DeviceConnectStatus.DISCONNECTED.name());
        } else {
            // 重新连接前校验授权；授权拒绝时保持真实状态不变
            if (Boolean.FALSE.equals(dto.permissionGranted())) {
                throw new BusinessException(
                        ErrorCode.BAD_REQUEST,
                        "蓝牙与健康数据授权已拒绝，无法重新连接"
                );
            }
            if (dto.deviceSn() != null && !dto.deviceSn().isBlank()) {
                device.setDeviceSn(dto.deviceSn().trim());
            }
            device.setConnectStatus(Boolean.TRUE.equals(dto.simulateFailure())
                    ? DeviceConnectStatus.FAILED.name()
                    : DeviceConnectStatus.CONNECTED.name());
        }

        device.setUpdatedAt(now);
        userDeviceMapper.updateById(device);

        DeviceCatalog catalog = deviceCatalogMapper.selectById(device.getCatalogId());
        return buildUserDeviceVO(device, catalog);
    }

    /**
     * 从已连接的智能监测设备同步测量数据并评估健康预警（支持真实蓝牙实测上报与模拟演示两种模式）
     *
     * @param currentUserId 当前登录用户标识
     * @param deviceId      用户设备主键标识
     * @param dto           同步可选配置或实测上报明细参数
     * @return 同步结果与触发的预警列表视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public DeviceSyncResultVO syncDevice(Long currentUserId, Long deviceId, SyncDeviceDTO dto) {
        // 1、校验设备归属与当前连接状态（未连接设备不可直接同步）
        UserDevice device = requireOwnedDevice(currentUserId, deviceId);
        if (!DeviceConnectStatus.CONNECTED.name().equals(device.getConnectStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "设备当前未连接，请先连接后再同步数据");
        }

        DeviceCatalog catalog = deviceCatalogMapper.selectById(device.getCatalogId());
        LocalDateTime now = LocalDateTime.now();
        String nowText = DateTimeUtil.formatDateTime(now);

        List<HealthMetricRecordVO> syncedMetrics = new ArrayList<>();
        List<HealthWarningVO> triggeredWarnings = new ArrayList<>();

        // 2、判断本次同步属于真实设备上报还是模拟演示同步，分别写入指标并评估预警
        boolean isRealSync = dto != null && dto.metrics() != null && !dto.metrics().isEmpty();
        List<HealthMetricType> syncedTypes;
        if (isRealSync) {
            syncedTypes = syncRealMetricItems(
                    currentUserId,
                    device.getId(),
                    dto,
                    nowText,
                    syncedMetrics,
                    triggeredWarnings
            );
        } else {
            boolean simulateAbnormal = dto != null && Boolean.TRUE.equals(dto.simulateAbnormal());
            syncedTypes = syncSimulatedMetrics(
                    currentUserId,
                    device.getId(),
                    catalog,
                    simulateAbnormal,
                    nowText,
                    syncedMetrics,
                    triggeredWarnings
            );
        }

        // 3、更新设备最近同步时间并组装中文同步摘要
        device.setLastSyncAt(now);
        device.setUpdatedAt(now);
        userDeviceMapper.updateById(device);

        String syncSummary = isRealSync
                ? buildRealSyncSummary(syncedTypes, syncedMetrics.size(), triggeredWarnings)
                : buildSyncSummary(syncedTypes, triggeredWarnings);
        return DeviceSyncResultVO.builder()
                .device(buildUserDeviceVO(device, catalog))
                .syncedAt(nowText)
                .syncSummary(syncSummary)
                .syncedMetrics(syncedMetrics)
                .triggeredWarnings(triggeredWarnings)
                .build();
    }

    /**
     * 移除当前用户已绑定的监测设备，并按确认策略决定是否同步清理历史数据
     *
     * @param currentUserId     当前登录用户标识
     * @param deviceId          用户设备主键标识
     * @param deleteHistoryData 是否同时删除该设备产生的历史测量记录
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteDevice(Long currentUserId, Long deviceId, boolean deleteHistoryData) {
        UserDevice device = requireOwnedDevice(currentUserId, deviceId);
        int affected = userDeviceMapper.deleteById(device.getId());
        if (affected <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "设备已被移除或状态异常");
        }
        if (deleteHistoryData) {
            healthDataService.deleteDeviceMetrics(currentUserId, device.getId());
        }
    }

    /**
     * 校验目标设备是否存在且归属当前登录用户
     *
     * @param currentUserId 当前登录用户标识
     * @param deviceId      用户设备主键标识
     * @return 校验通过的用户设备实体
     * @author xiaoqi
     * @date 2026-12-02
     */
    private UserDevice requireOwnedDevice(Long currentUserId, Long deviceId) {
        if (deviceId == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "设备标识不能为空");
        }
        UserDevice device = userDeviceMapper.selectById(deviceId);
        if (device == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "未找到指定的监测设备");
        }
        if (!Objects.equals(device.getUserId(), currentUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权操作他人的监测设备");
        }
        return device;
    }

    /**
     * 按类别编码解析精确设备类别，针对 ALL/RECOMMENDED/OTHER 特殊页签返回空
     *
     * @param normalizedCategory 大写后的类别参数
     * @return 精确设备类别枚举或 null
     * @author xiaoqi
     * @date 2026-12-02
     */
    private DeviceCategory resolveExactCategoryIfNeeded(String normalizedCategory) {
        if (normalizedCategory.isEmpty()
                || CATEGORY_ALL.equals(normalizedCategory)
                || CATEGORY_RECOMMENDED.equals(normalizedCategory)
                || CATEGORY_OTHER.equals(normalizedCategory)) {
            return null;
        }
        return DeviceCategory.fromCode(normalizedCategory);
    }

    /**
     * 判断设备目录条目是否符合前端类别筛选条件
     *
     * @param catalog            兼容设备目录实体
     * @param normalizedCategory 大写类别参数
     * @param exactCategory      精确类别枚举（可为空）
     * @param hasKeyword         是否包含搜索关键词
     * @return 是否命中筛选条件
     * @author xiaoqi
     * @date 2026-12-02
     */
    private boolean matchesCategoryFilter(
            DeviceCatalog catalog,
            String normalizedCategory,
            DeviceCategory exactCategory,
            boolean hasKeyword
    ) {
        if (normalizedCategory.isEmpty() || CATEGORY_ALL.equals(normalizedCategory)) {
            return true;
        }
        if (CATEGORY_RECOMMENDED.equals(normalizedCategory)) {
            // 输入关键词搜索时在全兼容目录中检索，未输入关键词时仅展示推荐型号
            return hasKeyword || isRecommendedModel(catalog.getModelName());
        }
        if (CATEGORY_OTHER.equals(normalizedCategory)) {
            return catalog.getCategory() != null
                    && OTHER_CATEGORY_CODES.contains(catalog.getCategory().toUpperCase(Locale.ROOT));
        }
        return exactCategory != null
                && exactCategory.name().equalsIgnoreCase(catalog.getCategory());
    }

    /**
     * 判断设备目录条目是否匹配搜索关键词（型号、品牌或类别中文名）
     *
     * @param catalog           兼容设备目录实体
     * @param normalizedKeyword 小写关键词
     * @return 是否匹配
     * @author xiaoqi
     * @date 2026-12-02
     */
    private boolean matchesKeyword(DeviceCatalog catalog, String normalizedKeyword) {
        if (normalizedKeyword.isEmpty()) {
            return true;
        }
        String modelName = catalog.getModelName() == null
                ? ""
                : catalog.getModelName().toLowerCase(Locale.ROOT);
        String brand = catalog.getBrand() == null
                ? ""
                : catalog.getBrand().toLowerCase(Locale.ROOT);
        String categoryLabel = DeviceCategory.resolveLabel(catalog.getCategory())
                .toLowerCase(Locale.ROOT);
        return modelName.contains(normalizedKeyword)
                || brand.contains(normalizedKeyword)
                || categoryLabel.contains(normalizedKeyword);
    }

    /**
     * 构建目录排序比较器，保证推荐页签下常用型号优先排前
     *
     * @param normalizedCategory 大写类别参数
     * @return 比较器实例
     * @author xiaoqi
     * @date 2026-12-02
     */
    private Comparator<DeviceCatalog> buildCatalogComparator(String normalizedCategory) {
        if (CATEGORY_RECOMMENDED.equals(normalizedCategory)) {
            return Comparator
                    .comparingInt((DeviceCatalog item) -> {
                        int idx = RECOMMENDED_MODELS.indexOf(item.getModelName());
                        return idx >= 0 ? idx : Integer.MAX_VALUE;
                    })
                    .thenComparing(DeviceCatalog::getId);
        }
        return Comparator.comparing(DeviceCatalog::getId);
    }

    /**
     * 判断设备型号是否属于默认推荐展示型号
     *
     * @param modelName 设备型号名称
     * @return 是否推荐
     * @author xiaoqi
     * @date 2026-12-02
     */
    private boolean isRecommendedModel(String modelName) {
        return modelName != null && RECOMMENDED_MODELS.contains(modelName);
    }

    /**
     * 查询当前用户已绑定的设备，并按目录主键建立最近记录映射
     *
     * @param currentUserId 当前登录用户标识
     * @return 目录主键到用户设备的映射
     * @author xiaoqi
     * @date 2026-12-02
     */
    private Map<Long, UserDevice> loadUserBoundDeviceMap(Long currentUserId) {
        List<UserDevice> userDevices = userDeviceMapper.selectList(
                new LambdaQueryWrapper<UserDevice>()
                        .eq(UserDevice::getUserId, currentUserId)
                        .orderByDesc(UserDevice::getUpdatedAt, UserDevice::getId)
        );
        Map<Long, UserDevice> map = new LinkedHashMap<>();
        for (UserDevice item : userDevices) {
            map.putIfAbsent(item.getCatalogId(), item);
        }
        return map;
    }

    /**
     * 批量查询兼容设备目录并转为按主键索引的映射
     *
     * @param catalogIds 目录主键集合
     * @return 目录主键到目录实体的映射
     * @author xiaoqi
     * @date 2026-12-02
     */
    private Map<Long, DeviceCatalog> loadCatalogMapByIds(Set<Long> catalogIds) {
        if (catalogIds == null || catalogIds.isEmpty()) {
            return Map.of();
        }
        List<DeviceCatalog> catalogs = deviceCatalogMapper.selectList(
                new LambdaQueryWrapper<DeviceCatalog>().in(DeviceCatalog::getId, catalogIds)
        );
        Map<Long, DeviceCatalog> map = new LinkedHashMap<>();
        for (DeviceCatalog item : catalogs) {
            map.put(item.getId(), item);
        }
        return map;
    }

    /**
     * 查询当前用户是否已绑定过同一目录型号的未删除设备
     *
     * @param currentUserId 当前登录用户标识
     * @param catalogId     兼容设备目录主键
     * @return 已绑定设备实体或 null
     * @author xiaoqi
     * @date 2026-12-02
     */
    private UserDevice findExistingSameCatalogDevice(Long currentUserId, Long catalogId) {
        List<UserDevice> list = userDeviceMapper.selectList(
                new LambdaQueryWrapper<UserDevice>()
                        .eq(UserDevice::getUserId, currentUserId)
                        .eq(UserDevice::getCatalogId, catalogId)
                        .orderByDesc(UserDevice::getUpdatedAt, UserDevice::getId)
                        .last("LIMIT 1")
        );
        return list.isEmpty() ? null : list.get(0);
    }

    /**
     * 将用户设备实体与目录信息组装为完整视图
     *
     * @param device  用户设备实体
     * @param catalog 关联目录实体
     * @return 用户设备视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    private UserDeviceVO buildUserDeviceVO(UserDevice device, DeviceCatalog catalog) {
        List<String> metrics = catalog == null
                ? List.of()
                : parseSupportedMetrics(catalog.getSupportedMetricsJson());
        return UserDeviceVO.from(device, catalog, metrics);
    }

    /**
     * 将支持指标清单 JSON 文本安全解析为字符串列表
     *
     * @param jsonText 序列化的指标列表文本
     * @return 指标编码列表（异常时兜底空列表）
     * @author xiaoqi
     * @date 2026-12-02
     */
    private List<String> parseSupportedMetrics(String jsonText) {
        if (jsonText == null || jsonText.isBlank()) {
            return List.of();
        }
        try {
            List<String> parsed = objectMapper.readValue(jsonText, new TypeReference<List<String>>() {
            });
            return parsed == null ? List.of() : parsed;
        } catch (Exception ex) {
            log.warn("解析设备支持指标列表失败，使用空列表兜底：{}", ex.getMessage());
            return List.of();
        }
    }

    /**
     * 解析设备显示名称，未指定时回退使用设备型号名称
     *
     * @param requestedAlias 用户传入名称
     * @param modelName      默认型号名称
     * @return 规范化后的设备显示名称
     * @author xiaoqi
     * @date 2026-12-02
     */
    private String resolveAliasName(String requestedAlias, String modelName) {
        if (requestedAlias != null && !requestedAlias.isBlank()) {
            return requestedAlias.trim();
        }
        return modelName;
    }

    /**
     * 生成模拟蓝牙设备唯一识别码
     *
     * @param categoryCode 设备类别编码
     * @return 模拟识别码字符串
     * @author xiaoqi
     * @date 2026-12-02
     */
    private String generateSimulatedDeviceSn(String categoryCode) {
        String prefix = categoryCode == null || categoryCode.isBlank()
                ? "DEV"
                : categoryCode.trim().toUpperCase(Locale.ROOT);
        if (prefix.length() > 4) {
            prefix = prefix.substring(0, 4);
        }
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        return "SIM-" + prefix + "-" + suffix;
    }

    /**
     * 安全匹配系统健康监测指标枚举（过滤暂未纳入预警评估的扩展指标如体重）
     *
     * @param metricCode 指标编码
     * @return 匹配的指标枚举或 null
     * @author xiaoqi
     * @date 2026-12-02
     */
    private HealthMetricType findSupportedHealthMetric(String metricCode) {
        if (metricCode == null || metricCode.isBlank()) {
            return null;
        }
        for (HealthMetricType type : HealthMetricType.values()) {
            if (type.name().equalsIgnoreCase(metricCode.trim())) {
                return type;
            }
        }
        return null;
    }

    /**
     * 构造单次设备同步的模拟测量参数（正常态保持安全波动，异常态用于验证预警联动）
     *
     * @param metricType       健康指标枚举
     * @param simulateAbnormal 是否生成偏离参考范围的异常数值
     * @param measuredAtText   当前测量时间文本
     * @return 指标录入参数对象
     * @author xiaoqi
     * @date 2026-12-02
     */
    private CreateHealthMetricDTO buildSimulatedMetricDTO(
            HealthMetricType metricType,
            boolean simulateAbnormal,
            String measuredAtText
    ) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return switch (metricType) {
            case BLOOD_PRESSURE -> simulateAbnormal
                    ? new CreateHealthMetricDTO(
                            metricType.name(),
                            BigDecimal.valueOf(152 + random.nextInt(8)),
                            BigDecimal.valueOf(96 + random.nextInt(6)),
                            measuredAtText
                    )
                    : new CreateHealthMetricDTO(
                            metricType.name(),
                            BigDecimal.valueOf(116 + random.nextInt(7)),
                            BigDecimal.valueOf(74 + random.nextInt(6)),
                            measuredAtText
                    );
            case HEART_RATE -> simulateAbnormal
                    ? new CreateHealthMetricDTO(
                            metricType.name(),
                            BigDecimal.valueOf(115 + random.nextInt(10)),
                            null,
                            measuredAtText
                    )
                    : new CreateHealthMetricDTO(
                            metricType.name(),
                            BigDecimal.valueOf(70 + random.nextInt(9)),
                            null,
                            measuredAtText
                    );
            case BLOOD_GLUCOSE -> simulateAbnormal
                    ? new CreateHealthMetricDTO(
                            metricType.name(),
                            BigDecimal.valueOf(11.2 + random.nextInt(10) * 0.1),
                            null,
                            measuredAtText
                    )
                    : new CreateHealthMetricDTO(
                            metricType.name(),
                            BigDecimal.valueOf(5.2 + random.nextInt(6) * 0.1),
                            null,
                            measuredAtText
                    );
            case BLOOD_OXYGEN -> simulateAbnormal
                    ? new CreateHealthMetricDTO(
                            metricType.name(),
                            BigDecimal.valueOf(90 + random.nextInt(3)),
                            null,
                            measuredAtText
                    )
                    : new CreateHealthMetricDTO(
                            metricType.name(),
                            BigDecimal.valueOf(97 + random.nextInt(3)),
                            null,
                            measuredAtText
                    );
        };
    }

    /**
     * 批量校验并写入真实蓝牙设备采集的实测健康指标
     *
     * @param currentUserId     当前登录用户标识
     * @param deviceId          用户设备主键标识
     * @param dto               包含实测明细的同步请求
     * @param fallbackTimeText  默认采样时间文本
     * @param syncedMetrics     已同步指标收集列表
     * @param triggeredWarnings 已触发预警收集列表
     * @return 本次实际同步的指标类型集合（去重保持顺序）
     * @author xiaoqi
     * @date 2026-12-02
     */
    private List<HealthMetricType> syncRealMetricItems(
            Long currentUserId,
            Long deviceId,
            SyncDeviceDTO dto,
            String fallbackTimeText,
            List<HealthMetricRecordVO> syncedMetrics,
            List<HealthWarningVO> triggeredWarnings
    ) {
        List<SyncMetricItemDTO> items = dto.metrics();
        if (items.size() > MAX_SYNC_METRIC_BATCH_SIZE) {
            throw new BusinessException(
                    ErrorCode.BAD_REQUEST,
                    "单次同步测量记录不能超过 " + MAX_SYNC_METRIC_BATCH_SIZE + " 条"
            );
        }

        MetricSourceType sourceType = resolveDeviceSyncSourceType(dto.sourceType());
        List<HealthMetricType> syncedTypes = new ArrayList<>();
        for (SyncMetricItemDTO item : items) {
            HealthMetricType metricType = HealthMetricType.fromCode(item.metricType());
            if (!syncedTypes.contains(metricType)) {
                syncedTypes.add(metricType);
            }
            String measuredAt = (item.measuredAt() == null || item.measuredAt().isBlank())
                    ? fallbackTimeText
                    : item.measuredAt().trim();
            CreateHealthMetricDTO metricDTO = new CreateHealthMetricDTO(
                    metricType.name(),
                    item.valuePrimary(),
                    item.valueSecondary(),
                    measuredAt
            );
            recordAndCollect(currentUserId, deviceId, metricDTO, sourceType, syncedMetrics, triggeredWarnings);
        }
        return syncedTypes;
    }

    /**
     * 按设备目录支持范围生成模拟测量数据并写入健康记录
     *
     * @param currentUserId     当前登录用户标识
     * @param deviceId          用户设备主键标识
     * @param catalog           兼容设备目录信息
     * @param simulateAbnormal  是否模拟偏离正常范围的指标值
     * @param measuredAtText    当前同步时间文本
     * @param syncedMetrics     已同步指标收集列表
     * @param triggeredWarnings 已触发预警收集列表
     * @return 本次实际同步的指标类型集合
     * @author xiaoqi
     * @date 2026-12-02
     */
    private List<HealthMetricType> syncSimulatedMetrics(
            Long currentUserId,
            Long deviceId,
            DeviceCatalog catalog,
            boolean simulateAbnormal,
            String measuredAtText,
            List<HealthMetricRecordVO> syncedMetrics,
            List<HealthWarningVO> triggeredWarnings
    ) {
        List<String> supportedCodes = catalog == null
                ? List.of()
                : parseSupportedMetrics(catalog.getSupportedMetricsJson());
        List<HealthMetricType> syncableTypes = supportedCodes.stream()
                .map(this::findSupportedHealthMetric)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        for (HealthMetricType metricType : syncableTypes) {
            CreateHealthMetricDTO metricDTO = buildSimulatedMetricDTO(metricType, simulateAbnormal, measuredAtText);
            recordAndCollect(
                    currentUserId,
                    deviceId,
                    metricDTO,
                    MetricSourceType.SIMULATED,
                    syncedMetrics,
                    triggeredWarnings
            );
        }
        return syncableTypes;
    }

    /**
     * 调用健康数据服务写入单条设备记录，并收集落库结果与预警触发情况
     *
     * @param currentUserId     当前登录用户标识
     * @param deviceId          用户设备主键标识
     * @param metricDTO         单条健康指标参数
     * @param sourceType        数据来源枚举
     * @param syncedMetrics     已同步指标收集列表
     * @param triggeredWarnings 已触发预警收集列表
     * @author xiaoqi
     * @date 2026-12-02
     */
    private void recordAndCollect(
            Long currentUserId,
            Long deviceId,
            CreateHealthMetricDTO metricDTO,
            MetricSourceType sourceType,
            List<HealthMetricRecordVO> syncedMetrics,
            List<HealthWarningVO> triggeredWarnings
    ) {
        CreateHealthMetricResultVO result = healthDataService.recordDeviceMetric(
                currentUserId,
                deviceId,
                metricDTO,
                sourceType
        );
        if (result.record() != null) {
            syncedMetrics.add(result.record());
        }
        if (result.triggeredWarning() != null) {
            triggeredWarnings.add(result.triggeredWarning());
        }
    }

    /**
     * 解析真实设备同步时的来源分类，未指定或未知编码时默认归类为设备同步
     *
     * @param sourceCode 来源编码文本
     * @return 解析后的来源枚举
     * @author xiaoqi
     * @date 2026-12-02
     */
    private MetricSourceType resolveDeviceSyncSourceType(String sourceCode) {
        if (sourceCode != null && !sourceCode.isBlank()) {
            for (MetricSourceType type : MetricSourceType.values()) {
                if (type.name().equalsIgnoreCase(sourceCode.trim())) {
                    return type;
                }
            }
        }
        return MetricSourceType.DEVICE_SYNC;
    }

    /**
     * 组装真实蓝牙设备同步完成后的中文摘要文案
     *
     * @param syncedTypes       本次同步的核心指标枚举列表
     * @param recordCount       实际写入的记录条数
     * @param triggeredWarnings 本次触发的健康预警列表
     * @return 中文同步摘要文案
     * @author xiaoqi
     * @date 2026-12-02
     */
    private String buildRealSyncSummary(
            List<HealthMetricType> syncedTypes,
            int recordCount,
            List<HealthWarningVO> triggeredWarnings
    ) {
        String labels = syncedTypes.stream()
                .map(HealthMetricType::getLabel)
                .collect(Collectors.joining("、"));
        String base = "已同步蓝牙实测" + (labels.isEmpty() ? "健康数据" : labels) + "（共 " + recordCount + " 条）";
        if (triggeredWarnings != null && !triggeredWarnings.isEmpty()) {
            return base + "，并触发 " + triggeredWarnings.size() + " 条健康预警";
        }
        return base;
    }

    /**
     * 组装设备数据同步完成后的中文摘要文案
     *
     * @param syncableTypes     本次同步的核心指标枚举列表
     * @param triggeredWarnings 本次触发的健康预警列表
     * @return 中文同步摘要文案
     * @author xiaoqi
     * @date 2026-12-02
     */
    private String buildSyncSummary(
            List<HealthMetricType> syncableTypes,
            List<HealthWarningVO> triggeredWarnings
    ) {
        if (syncableTypes.isEmpty()) {
            return "已完成模拟同步（体重等非预警指标已更新同步时间，暂不纳入预警曲线）";
        }
        String labels = syncableTypes.stream()
                .map(HealthMetricType::getLabel)
                .collect(Collectors.joining("、"));
        String base = "已同步 " + syncableTypes.size() + " 项模拟指标（" + labels + "）";
        if (triggeredWarnings != null && !triggeredWarnings.isEmpty()) {
            return base + "，并触发 " + triggeredWarnings.size() + " 条健康预警";
        }
        return base;
    }
}
