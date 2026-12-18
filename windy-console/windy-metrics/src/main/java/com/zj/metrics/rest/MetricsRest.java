package com.zj.metrics.rest;

import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.metrics.entity.*;
import com.zj.metrics.entity.dashboard.MetricDeliveryDto;
import com.zj.metrics.entity.dashboard.MetricEfficiencyDto;
import com.zj.metrics.entity.dashboard.MetricOverviewDto;
import com.zj.metrics.entity.dashboard.MetricQualityDto;
import com.zj.metrics.entity.dashboard.MetricRisksDto;
import com.zj.metrics.entity.dashboard.MetricStabilityDto;
import com.zj.metrics.service.DashboardService;
import com.zj.metrics.service.MetricsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/v1/devops/metric")
public class MetricsRest {

    private final MetricsService metricsService;
    private final DashboardService dashboardService;

    public MetricsRest(MetricsService metricsService, DashboardService dashboardService) {
        this.metricsService = metricsService;
        this.dashboardService = dashboardService;
    }

    @GetMapping("/demand/statistics")
    @RequiresPermission(PermissionPoint.METRICS_READ)
    public ResponseMeta<List<DemandStatisticsDto>> getDemandStatistics() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, metricsService.getDemandStatistics());
    }

    @GetMapping("/demand/status/statistics")
    @RequiresPermission(PermissionPoint.METRICS_READ)
    public ResponseMeta<List<DemandStatusStatisticsDto>> getDemandStatusStatistics() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, metricsService.getDemandStatusStatistics());
    }

    @GetMapping("/system/healthy")
    @RequiresPermission(PermissionPoint.METRICS_READ)
    public ResponseMeta<HealthyMetricDto> getSystemHealthy() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, metricsService.getSystemHealthy());
    }

    @GetMapping("/demand/workload")
    @RequiresPermission(PermissionPoint.METRICS_READ)
    public ResponseMeta<List<DemandDelayWorkloadDto>> getDemandWorkload(@RequestParam("startTime") Long startTime) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, metricsService.getDemandWorkload(startTime));
    }

    @GetMapping("/bug/statistics")
    @RequiresPermission(PermissionPoint.METRICS_READ)
    public ResponseMeta<List<BugStatusStatisticsDto>> getBugStatusStatistics(@RequestParam("startTime") Long startTime) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, metricsService.getBugStatusStatistics(startTime));
    }

    @GetMapping("/healthy/statistics")
    @RequiresPermission(PermissionPoint.METRICS_READ)
    public ResponseMeta<List<HealthyStatisticsDto>> getSystemHealthyStatistics(@RequestParam("startTime") Long startTime) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, metricsService.getSystemHealthyStatistics(startTime));
    }

    @GetMapping("/dashboard/overview")
    @RequiresPermission(PermissionPoint.METRICS_READ)
    public ResponseMeta<MetricOverviewDto> getDashboardOverview(
        @RequestParam(value = "days", required = false, defaultValue = "30") Integer days,
        @RequestParam(value = "spaceId", required = false) String spaceId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, dashboardService.getOverview(days, spaceId));
    }

    @GetMapping("/dashboard/delivery")
    @RequiresPermission(PermissionPoint.METRICS_READ)
    public ResponseMeta<MetricDeliveryDto> getDashboardDelivery(
        @RequestParam(value = "days", required = false, defaultValue = "30") Integer days,
        @RequestParam(value = "spaceId", required = false) String spaceId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, dashboardService.getDelivery(days, spaceId));
    }

    @GetMapping("/dashboard/quality")
    @RequiresPermission(PermissionPoint.METRICS_READ)
    public ResponseMeta<MetricQualityDto> getDashboardQuality(
        @RequestParam(value = "days", required = false, defaultValue = "30") Integer days,
        @RequestParam(value = "spaceId", required = false) String spaceId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, dashboardService.getQuality(days, spaceId));
    }

    @GetMapping("/dashboard/stability")
    @RequiresPermission(PermissionPoint.METRICS_READ)
    public ResponseMeta<MetricStabilityDto> getDashboardStability(
        @RequestParam(value = "days", required = false, defaultValue = "30") Integer days,
        @RequestParam(value = "spaceId", required = false) String spaceId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, dashboardService.getStability(days, spaceId));
    }

    @GetMapping("/dashboard/efficiency")
    @RequiresPermission(PermissionPoint.METRICS_READ)
    public ResponseMeta<MetricEfficiencyDto> getDashboardEfficiency(
        @RequestParam(value = "days", required = false, defaultValue = "30") Integer days,
        @RequestParam(value = "spaceId", required = false) String spaceId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, dashboardService.getEfficiency(days, spaceId));
    }

    @GetMapping("/dashboard/risks")
    @RequiresPermission(PermissionPoint.METRICS_READ)
    public ResponseMeta<MetricRisksDto> getDashboardRisks(
        @RequestParam(value = "spaceId", required = false) String spaceId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, dashboardService.getRisks(spaceId));
    }
}
