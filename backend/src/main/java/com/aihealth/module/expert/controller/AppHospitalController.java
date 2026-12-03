package com.aihealth.module.expert.controller;

import com.aihealth.common.result.Result;
import com.aihealth.module.expert.service.HospitalService;
import com.aihealth.module.expert.vo.HospitalListVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 患者端附近医院信息查询与距离计算控制层
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@Tag(name = "App-附近医院")
@RestController
@RequestMapping("/api/app/hospitals")
@RequiredArgsConstructor
public class AppHospitalController {

    private final HospitalService hospitalService;

    /**
     * 根据可选经纬度、城市及搜索词查询附近医院列表
     *
     * @param latitude  当前定位纬度（可选）
     * @param longitude 当前定位经度（可选）
     * @param city      城市筛选条件（可选）
     * @param keyword   医院名称、地址或等级关键词（可选）
     * @param page      当前页码（默认 1）
     * @param pageSize  每页条数（默认 10）
     * @return 附近医院分页列表响应
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Operation(summary = "查询附近医院列表与距离")
    @GetMapping
    public Result<HospitalListVO> listNearbyHospitals(
            @RequestParam(required = false) Double latitude,
            @RequestParam(required = false) Double longitude,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer pageSize
    ) {
        return Result.ok(hospitalService.listNearbyHospitals(
                latitude, longitude, city, keyword, page, pageSize));
    }
}
