package com.aihealth.module.device.controller;

import com.aihealth.common.result.Result;
import com.aihealth.module.device.dto.BindDeviceDTO;
import com.aihealth.module.device.dto.RenameDeviceDTO;
import com.aihealth.module.device.dto.SyncDeviceDTO;
import com.aihealth.module.device.dto.UpdateDeviceConnectionDTO;
import com.aihealth.module.device.service.DeviceService;
import com.aihealth.module.device.vo.DeviceCatalogVO;
import com.aihealth.module.device.vo.DeviceSyncResultVO;
import com.aihealth.module.device.vo.UserDeviceVO;
import com.aihealth.security.SecurityUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 患者端智能监测设备管理控制层（仅允许访问与操作当前登录用户本人设备）
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Tag(name = "App-智能监测设备")
@RestController
@RequestMapping("/api/app/devices")
@RequiredArgsConstructor
public class AppDeviceController {

    private final DeviceService deviceService;

    /**
     * 按分类和关键词查询兼容智能监测设备目录
     *
     * @param category 设备类别筛选（ALL / RECOMMENDED / OTHER / 具体设备类别编码）
     * @param keyword  搜索关键字
     * @return 兼容设备目录视图列表响应
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Operation(summary = "检索兼容智能监测设备目录")
    @GetMapping("/catalog")
    public Result<List<DeviceCatalogVO>> listCatalog(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String keyword
    ) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(deviceService.listCatalog(currentUserId, category, keyword));
    }

    /**
     * 查询当前用户已绑定的监测设备列表
     *
     * @return 已绑定设备列表响应
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Operation(summary = "查询我的智能监测设备列表")
    @GetMapping
    public Result<List<UserDeviceVO>> listUserDevices() {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(deviceService.listUserDevices(currentUserId));
    }

    /**
     * 获取当前用户指定监测设备的详细信息
     *
     * @param id 用户设备主键标识
     * @return 用户设备详情响应
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Operation(summary = "查询单个监测设备详情")
    @GetMapping("/{id}")
    public Result<UserDeviceVO> getDeviceDetail(@PathVariable Long id) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(deviceService.getUserDeviceDetail(currentUserId, id));
    }

    /**
     * 绑定并尝试连接兼容智能监测设备
     *
     * @param dto 绑定与蓝牙权限参数
     * @return 绑定后的设备视图响应
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Operation(summary = "绑定并连接智能监测设备")
    @PostMapping("/bind")
    public Result<UserDeviceVO> bindDevice(@Valid @RequestBody BindDeviceDTO dto) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(deviceService.bindDevice(currentUserId, dto));
    }

    /**
     * 重命名当前用户已绑定的监测设备
     *
     * @param id  用户设备主键标识
     * @param dto 重命名请求参数
     * @return 更新后的设备视图响应
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Operation(summary = "重命名已绑定监测设备")
    @PutMapping("/{id}/rename")
    public Result<UserDeviceVO> renameDevice(
            @PathVariable Long id,
            @Valid @RequestBody RenameDeviceDTO dto
    ) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(deviceService.renameDevice(currentUserId, id, dto));
    }

    /**
     * 更新当前用户已绑定设备的连接状态（连接或断开）
     *
     * @param id  用户设备主键标识
     * @param dto 连接状态动作参数
     * @return 更新后的设备视图响应
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Operation(summary = "切换设备连接状态")
    @PutMapping("/{id}/connection")
    public Result<UserDeviceVO> updateConnection(
            @PathVariable Long id,
            @Valid @RequestBody UpdateDeviceConnectionDTO dto
    ) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(deviceService.updateConnection(currentUserId, id, dto));
    }

    /**
     * 触发已连接监测设备的数据同步并实时评估健康预警
     *
     * @param id  用户设备主键标识
     * @param dto 可选同步配置参数
     * @return 同步结果与预警响应
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Operation(summary = "同步监测设备最新数据")
    @PostMapping("/{id}/sync")
    public Result<DeviceSyncResultVO> syncDevice(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) SyncDeviceDTO dto
    ) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(deviceService.syncDevice(currentUserId, id, dto));
    }

    /**
     * 删除当前用户已绑定的监测设备，并按确认选项决定是否一并清理历史测量数据
     *
     * @param id                用户设备主键标识
     * @param deleteHistoryData 是否同步删除关联历史健康指标记录
     * @return 统一成功空响应
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Operation(summary = "删除已绑定监测设备")
    @DeleteMapping("/{id}")
    public Result<Void> deleteDevice(
            @PathVariable Long id,
            @RequestParam(defaultValue = "false") boolean deleteHistoryData
    ) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        deviceService.deleteDevice(currentUserId, id, deleteHistoryData);
        return Result.ok();
    }
}
