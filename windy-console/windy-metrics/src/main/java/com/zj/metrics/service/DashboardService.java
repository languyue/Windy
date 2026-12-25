package com.zj.metrics.service;

import com.zj.contract.interaction.metric.IMetricPipelineReader;
import com.zj.contract.interaction.metric.IMetricThresholdReader;
import com.zj.contract.interaction.metric.MetricThresholdView;
import com.zj.contract.interaction.metric.NodeFailureView;
import com.zj.contract.interaction.metric.PipelineRunView;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.domain.entity.bo.demand.BugBO;
import com.zj.domain.entity.bo.demand.DemandBO;
import com.zj.domain.entity.enums.BugStatus;
import com.zj.domain.entity.enums.DemandStatus;
import com.zj.domain.repository.demand.IBugQueryRepository;
import com.zj.domain.repository.demand.IDemandQueryRepository;
import com.zj.metrics.entity.dashboard.MetricDeliveryDto;
import com.zj.metrics.entity.dashboard.MetricEfficiencyDto;
import com.zj.metrics.entity.dashboard.MetricOverviewDto;
import com.zj.metrics.entity.dashboard.MetricQualityDto;
import com.zj.metrics.entity.dashboard.MetricRisksDto;
import com.zj.metrics.entity.dashboard.MetricStabilityDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 研发效能看板聚合服务。
 *
 * <p>按时间范围与空间维度聚合需求、缺陷、流水线执行数据，输出与前端看板契约一致的指标结构。
 * 空间维度仅作用于需求/缺陷类指标（流水线无空间归属，按全局口径统计）。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class DashboardService {

  private static final long DAY_MS = 24 * 60 * 60 * 1000L;
  private static final long HOUR_MS = 60 * 60 * 1000L;
  private static final int DEFAULT_DAYS = 30;
  private static final int MAX_DAYS = 365;
  private static final int MAX_FAILURE_NODES = 8;
  private static final int RISK_LIMIT = 6;
  private static final int RISK_AGING_DAYS = 7;
  private static final DateTimeFormatter BUCKET_LABEL_FORMATTER =
      DateTimeFormatter.ofPattern("MM-dd");

  private static final double DEFAULT_LEAD_TIME_MAX = 9d;
  private static final double DEFAULT_CYCLE_TIME_MAX = 5d;
  private static final double DEFAULT_DEPLOY_FREQUENCY_MIN = 6d;
  private static final double DEFAULT_CHANGE_FAILURE_RATE_MAX = 12d;
  private static final double DEFAULT_MTTR_MAX = 4d;

  private static final String GOOD_WHEN_UP = "up";
  private static final String GOOD_WHEN_DOWN = "down";
  private static final String STAGE_DEV = "dev";
  private static final String STAGE_STAGING = "staging";
  private static final String STAGE_PROD = "prod";
  private static final String ENV_PROD = "生产";
  private static final String ENV_STAGING = "预发";
  private static final String ENV_TEST = "测试";
  private static final String ENV_DEV = "开发";
  private static final String UNCLASSIFIED_TYPE = "未分类";
  private static final String UNASSIGNED_OWNER = "未指派";
  private static final String RISK_OVERDUE = "overdue";
  private static final String RISK_BLOCKED = "blocked";
  private static final String RISK_AGING = "aging";
  private static final String TYPE_DEMAND = "demand";
  private static final String TYPE_BUG = "bug";

  private final IDemandQueryRepository demandRepository;
  private final IBugQueryRepository bugRepository;
  private final IMetricThresholdReader thresholdReader;
  private final IMetricPipelineReader pipelineReader;

  public DashboardService(IDemandQueryRepository demandRepository,
      IBugQueryRepository bugRepository,
      IMetricThresholdReader thresholdReader,
      IMetricPipelineReader pipelineReader) {
    this.demandRepository = demandRepository;
    this.bugRepository = bugRepository;
    this.thresholdReader = thresholdReader;
    this.pipelineReader = pipelineReader;
  }

  /**
   * 总览 KPI（含可配置阈值与环比异常判定）
   */
  public MetricOverviewDto getOverview(Integer daysParam, String spaceId) {
    int days = normalizeDays(daysParam);
    Period period = buildPeriod(days);
    List<Bucket> buckets = buildBuckets(period);
    MetricThresholdView threshold = loadThreshold();
    List<DemandBO> demands = filterDemands(spaceId);
    List<BugBO> bugs = filterBugs(spaceId);
    List<PipelineRunView> runs = safeListRuns(period.prevStart, period.end);

    List<MetricOverviewDto.Kpi> kpis = new ArrayList<>();

    double throughput = countCompletedDemands(demands, period.start, period.end);
    double prevThroughput = countCompletedDemands(demands, period.prevStart, period.start);
    List<Double> throughputTrend = new ArrayList<>();
    for (Bucket bucket : buckets) {
      throughputTrend.add(countCompletedDemands(demands, bucket.start, bucket.end));
    }
    MetricOverviewDto.Kpi throughputKpi = buildKpi("throughput", "需求吞吐量", throughput, "个",
        calcDelta(throughput, prevThroughput), GOOD_WHEN_UP, "周期内进入「已验收」的需求数",
        null, throughputTrend);
    applyAbnormal(throughputKpi, null, null);
    kpis.add(throughputKpi);

    List<Double> leadValues = completedDemandValues(demands, period.start, period.end,
        this::leadTimeDays);
    List<Double> prevLeadValues = completedDemandValues(demands, period.prevStart, period.start,
        this::leadTimeDays);
    double leadTime = round1(mean(leadValues));
    double prevLeadTime = round1(mean(prevLeadValues));
    String leadExtra = leadValues.isEmpty() ? null
        : "P85 " + formatNumber(round1(percentile85(leadValues))) + " 天";
    List<Double> leadTrend = bucketMeanTrend(demands, buckets, this::leadTimeDays);
    MetricOverviewDto.Kpi leadKpi = buildKpi("leadTime", "前置时间 Lead Time", leadTime, "天",
        calcDelta(leadTime, prevLeadTime), GOOD_WHEN_DOWN, "需求从提出到验收通过的平均时长",
        leadExtra, leadTrend);
    applyAbnormal(leadKpi, thresholdValue(threshold.getLeadTimeMax(), DEFAULT_LEAD_TIME_MAX), null);
    kpis.add(leadKpi);

    List<Double> cycleValues = completedDemandValues(demands, period.start, period.end,
        this::cycleTimeDays);
    List<Double> prevCycleValues = completedDemandValues(demands, period.prevStart, period.start,
        this::cycleTimeDays);
    double cycleTime = round1(mean(cycleValues));
    double prevCycleTime = round1(mean(prevCycleValues));
    String cycleExtra = cycleValues.isEmpty() ? null
        : "P85 " + formatNumber(round1(percentile85(cycleValues))) + " 天";
    List<Double> cycleTrend = bucketMeanTrend(demands, buckets, this::cycleTimeDays);
    MetricOverviewDto.Kpi cycleKpi = buildKpi("cycleTime", "交付周期 Cycle Time", cycleTime, "天",
        calcDelta(cycleTime, prevCycleTime), GOOD_WHEN_DOWN, "需求从开始研发到验收通过的平均时长",
        cycleExtra, cycleTrend);
    applyAbnormal(cycleKpi, thresholdValue(threshold.getCycleTimeMax(), DEFAULT_CYCLE_TIME_MAX),
        null);
    kpis.add(cycleKpi);

    int prodSuccess = countSuccess(prodRuns(runs, period.start, period.end));
    int prevProdSuccess = countSuccess(prodRuns(runs, period.prevStart, period.start));
    double deployFrequency = round1(prodSuccess / (days / 7d));
    double prevDeployFrequency = round1(prevProdSuccess / (days / 7d));
    List<Double> deployTrend = new ArrayList<>();
    for (Bucket bucket : buckets) {
      int bucketSuccess = countSuccess(prodRuns(runs, bucket.start, bucket.end));
      deployTrend.add(round1(bucketSuccess / (bucket.days / 7d)));
    }
    MetricOverviewDto.Kpi deployKpi = buildKpi("deployFrequency", "部署频率", deployFrequency,
        "次/周", calcDelta(deployFrequency, prevDeployFrequency), GOOD_WHEN_UP,
        "生产环境成功部署的平均频率", "生产环境", deployTrend);
    applyAbnormal(deployKpi, null,
        thresholdValue(threshold.getDeployFrequencyMin(), DEFAULT_DEPLOY_FREQUENCY_MIN));
    kpis.add(deployKpi);

    int prodTotal = countSuccess(prodRuns(runs, period.start, period.end))
        + countFailed(prodRuns(runs, period.start, period.end));
    int prodFailed = countFailed(prodRuns(runs, period.start, period.end));
    int prevProdTotal = countSuccess(prodRuns(runs, period.prevStart, period.start))
        + countFailed(prodRuns(runs, period.prevStart, period.start));
    int prevProdFailed = countFailed(prodRuns(runs, period.prevStart, period.start));
    double changeFailureRate = prodTotal > 0 ? round1(prodFailed * 100d / prodTotal) : 0d;
    double prevChangeFailureRate = prevProdTotal > 0
        ? round1(prevProdFailed * 100d / prevProdTotal) : 0d;
    List<Double> failureRateTrend = new ArrayList<>();
    for (Bucket bucket : buckets) {
      int bucketSuccess = countSuccess(prodRuns(runs, bucket.start, bucket.end));
      int bucketFailed = countFailed(prodRuns(runs, bucket.start, bucket.end));
      int bucketTotal = bucketSuccess + bucketFailed;
      failureRateTrend.add(bucketTotal > 0 ? round1(bucketFailed * 100d / bucketTotal) : 0d);
    }
    MetricOverviewDto.Kpi failureRateKpi = buildKpi("changeFailureRate", "变更失败率",
        changeFailureRate, "%", calcDelta(changeFailureRate, prevChangeFailureRate),
        GOOD_WHEN_DOWN, "失败或回滚部署占总部署的比例", null, failureRateTrend);
    applyAbnormal(failureRateKpi,
        thresholdValue(threshold.getChangeFailureRateMax(), DEFAULT_CHANGE_FAILURE_RATE_MAX), null);
    kpis.add(failureRateKpi);

    double mttr = round1(mean(closedProdBugHours(bugs, period.start, period.end)));
    double prevMttr = round1(mean(closedProdBugHours(bugs, period.prevStart, period.start)));
    List<Double> mttrTrend = new ArrayList<>();
    for (Bucket bucket : buckets) {
      mttrTrend.add(round1(mean(closedProdBugHours(bugs, bucket.start, bucket.end))));
    }
    MetricOverviewDto.Kpi mttrKpi = buildKpi("mttr", "平均恢复时间 MTTR", mttr, "小时",
        calcDelta(mttr, prevMttr), GOOD_WHEN_DOWN, "线上缺陷从发现到恢复的平均时长", null,
        mttrTrend);
    applyAbnormal(mttrKpi, thresholdValue(threshold.getMttrMax(), DEFAULT_MTTR_MAX), null);
    kpis.add(mttrKpi);

    MetricOverviewDto dto = new MetricOverviewDto();
    dto.setDays(days);
    dto.setKpis(kpis);
    return dto;
  }

  /**
   * 交付效率：周期分解、在途分布、吞吐趋势、价值类型分布
   */
  public MetricDeliveryDto getDelivery(Integer daysParam, String spaceId) {
    int days = normalizeDays(daysParam);
    Period period = buildPeriod(days);
    List<Bucket> buckets = buildBuckets(period);
    List<DemandBO> demands = filterDemands(spaceId);
    List<String> labels = bucketLabels(buckets);

    MetricDeliveryDto dto = new MetricDeliveryDto();
    dto.setCycleBreakdown(buildCycleBreakdown(demands, buckets, labels));
    dto.setWipStatus(buildWipStatus(demands));
    dto.setFlowTrend(buildFlowTrend(demands, buckets, labels));
    dto.setDemandTypes(buildDemandTypes(demands, period));
    return dto;
  }

  /**
   * 质量：缺陷趋势、质量指标、环境分布
   */
  public MetricQualityDto getQuality(Integer daysParam, String spaceId) {
    int days = normalizeDays(daysParam);
    Period period = buildPeriod(days);
    List<Bucket> buckets = buildBuckets(period);
    List<BugBO> bugs = filterBugs(spaceId);
    List<DemandBO> demands = filterDemands(spaceId);

    MetricQualityDto dto = new MetricQualityDto();
    dto.setBugTrend(buildBugTrend(bugs, buckets));
    dto.setMetrics(buildQualityMetrics(bugs, demands, period));
    dto.setEnvDistribution(buildEnvDistribution(bugs, period));
    return dto;
  }

  /**
   * 稳定性：生产部署趋势、汇总、健康度
   */
  public MetricStabilityDto getStability(Integer daysParam, String spaceId) {
    int days = normalizeDays(daysParam);
    Period period = buildPeriod(days);
    List<Bucket> buckets = buildBuckets(period);
    List<PipelineRunView> runs = safeListRuns(period.start, period.end);
    List<DemandBO> demands = filterDemands(spaceId);
    List<BugBO> bugs = filterBugs(spaceId);

    List<Integer> success = new ArrayList<>();
    List<Integer> failed = new ArrayList<>();
    List<Double> failureRate = new ArrayList<>();
    int totalSuccess = 0;
    int totalFailed = 0;
    for (Bucket bucket : buckets) {
      List<PipelineRunView> bucketProdRuns = prodRuns(runs, bucket.start, bucket.end);
      int bucketSuccess = countSuccess(bucketProdRuns);
      int bucketFailed = countFailed(bucketProdRuns);
      int bucketTotal = bucketSuccess + bucketFailed;
      success.add(bucketSuccess);
      failed.add(bucketFailed);
      failureRate.add(bucketTotal > 0 ? round1(bucketFailed * 100d / bucketTotal) : 0d);
      totalSuccess += bucketSuccess;
      totalFailed += bucketFailed;
    }

    MetricStabilityDto.DeployTrend deployTrend = new MetricStabilityDto.DeployTrend();
    deployTrend.setBuckets(bucketLabels(buckets));
    deployTrend.setSuccess(success);
    deployTrend.setFailed(failed);
    deployTrend.setFailureRate(failureRate);

    MetricStabilityDto.Summary summary = new MetricStabilityDto.Summary();
    summary.setTotal(totalSuccess + totalFailed);
    summary.setSuccess(totalSuccess);
    summary.setFailed(totalFailed);

    MetricStabilityDto dto = new MetricStabilityDto();
    dto.setDeployTrend(deployTrend);
    dto.setSummary(summary);
    dto.setHealth(buildHealth(demands, bugs));
    return dto;
  }

  /**
   * 工程效能：流水线趋势、分阶段时长、失败节点
   */
  public MetricEfficiencyDto getEfficiency(Integer daysParam, String spaceId) {
    int days = normalizeDays(daysParam);
    Period period = buildPeriod(days);
    List<Bucket> buckets = buildBuckets(period);
    List<PipelineRunView> runs = safeListRuns(period.start, period.end);

    List<Integer> success = new ArrayList<>();
    List<Integer> failed = new ArrayList<>();
    List<Double> avgDuration = new ArrayList<>();
    for (Bucket bucket : buckets) {
      List<PipelineRunView> bucketRuns = runsBetween(runs, bucket.start, bucket.end);
      success.add(countSuccess(bucketRuns));
      failed.add(countFailed(bucketRuns));
      avgDuration.add(round1(mean(runDurationsMinutes(bucketRuns))));
    }

    List<MetricEfficiencyDto.StageItem> stages = Arrays.asList(
        buildStage(STAGE_DEV, "开发环境", meanDurationMinutes(runs, period, STAGE_DEV)),
        buildStage(STAGE_STAGING, "预发环境", meanDurationMinutes(runs, period, STAGE_STAGING)),
        buildStage(STAGE_PROD, "生产环境", meanDurationMinutes(runs, period, STAGE_PROD)));

    List<MetricEfficiencyDto.FailureNode> failureNodes = new ArrayList<>();
    for (NodeFailureView view : safeFailedNodes(period.start, period.end)) {
      if (failureNodes.size() >= MAX_FAILURE_NODES) {
        break;
      }
      MetricEfficiencyDto.FailureNode node = new MetricEfficiencyDto.FailureNode();
      node.setName(view.getNodeName());
      node.setCount(view.getCount());
      failureNodes.add(node);
    }

    MetricEfficiencyDto.PipelineTrend pipelineTrend = new MetricEfficiencyDto.PipelineTrend();
    pipelineTrend.setBuckets(bucketLabels(buckets));
    pipelineTrend.setSuccess(success);
    pipelineTrend.setFailed(failed);
    pipelineTrend.setAvgDuration(avgDuration);

    MetricEfficiencyDto dto = new MetricEfficiencyDto();
    dto.setPipelineTrend(pipelineTrend);
    dto.setStages(stages);
    dto.setFailureNodes(failureNodes);
    return dto;
  }

  /**
   * 风险项：逾期/阻塞/滞留的未完成需求与缺陷
   */
  public MetricRisksDto getRisks(String spaceId) {
    long now = System.currentTimeMillis();
    List<MetricRisksDto.RiskItem> candidates = new ArrayList<>();
    for (DemandBO demand : filterDemands(spaceId)) {
      Integer status = demand.getStatus();
      if (Objects.equals(status, DemandStatus.ACCEPT_PASSED.getType())
          || Objects.equals(status, DemandStatus.REFUSED.getType())) {
        continue;
      }
      MetricRisksDto.RiskItem item = evaluateRisk(TYPE_DEMAND, "需求", demand.getDemandId(),
          demand.getDemandName(), demand.getSpaceId(), statusNameOfDemand(status),
          demand.getAcceptorName(), demand.getProposerName(), demand.getCreateTime(),
          demand.getExpectTime(), Objects.equals(status, DemandStatus.NOT_HANDLE.getType()), now);
      if (Objects.nonNull(item)) {
        candidates.add(item);
      }
    }
    for (BugBO bug : filterBugs(spaceId)) {
      Integer status = bug.getStatus();
      if (Objects.equals(status, BugStatus.PUBLISHED.getType())) {
        continue;
      }
      MetricRisksDto.RiskItem item = evaluateRisk(TYPE_BUG, "缺陷", bug.getBugId(),
          bug.getBugName(), bug.getSpaceId(), statusNameOfBug(status), bug.getAcceptorName(),
          bug.getProposerName(), bug.getCreateTime(), bug.getExpectTime(),
          Objects.equals(status, BugStatus.NOT_HANDLE.getType()), now);
      if (Objects.nonNull(item)) {
        candidates.add(item);
      }
    }
    candidates.sort((left, right) -> {
      int orderCompare = Integer.compare(riskOrder(left.getRisk()), riskOrder(right.getRisk()));
      if (orderCompare != 0) {
        return orderCompare;
      }
      int stayCompare = Integer.compare(right.getStayDays(), left.getStayDays());
      if (stayCompare != 0) {
        return stayCompare;
      }
      return StringUtils.defaultString(left.getId()).compareTo(StringUtils.defaultString(right.getId()));
    });
    List<MetricRisksDto.RiskItem> items = candidates.size() > RISK_LIMIT
        ? new ArrayList<>(candidates.subList(0, RISK_LIMIT)) : candidates;

    MetricRisksDto.Summary summary = new MetricRisksDto.Summary();
    summary.setOverdue((int) items.stream()
        .filter(item -> RISK_OVERDUE.equals(item.getRisk())).count());
    summary.setAging((int) items.stream()
        .filter(item -> RISK_AGING.equals(item.getRisk())).count());
    summary.setBlocked((int) items.stream()
        .filter(item -> RISK_BLOCKED.equals(item.getRisk())).count());

    MetricRisksDto dto = new MetricRisksDto();
    dto.setSummary(summary);
    dto.setItems(items);
    return dto;
  }

  private void applyAbnormal(MetricOverviewDto.Kpi kpi, Double max, Double min) {
    List<String> reasons = new ArrayList<>();
    double value = Objects.isNull(kpi.getValue()) ? 0d : kpi.getValue();
    if (Objects.nonNull(max) && value > max) {
      reasons.add(thresholdText("高于预警值", max, kpi.getUnit()));
    }
    if (Objects.nonNull(min) && value < min) {
      reasons.add(thresholdText("低于预警值", min, kpi.getUnit()));
    }
    double delta = Objects.isNull(kpi.getDelta()) ? 0d : kpi.getDelta();
    long pct = Math.abs(Math.round(delta * 100));
    boolean worse = GOOD_WHEN_UP.equals(kpi.getGoodWhen()) ? delta < 0 : delta > 0;
    if (pct != 0 && worse) {
      reasons.add("较上周期" + (delta > 0 ? "上升" : "下降") + " " + pct + "%");
    }
    kpi.setAbnormal(!reasons.isEmpty());
    kpi.setAbnormalText(String.join("，", reasons));
  }

  private String thresholdText(String prefix, Double limit, String unit) {
    String limitText = formatNumber(limit);
    return "%".equals(unit) ? prefix + " " + limitText + "%" : prefix + " " + limitText + " " + unit;
  }

  private MetricOverviewDto.Kpi buildKpi(String key, String label, double value, String unit,
      double delta, String goodWhen, String hint, String extra, List<Double> trend) {
    MetricOverviewDto.Kpi kpi = new MetricOverviewDto.Kpi();
    kpi.setKey(key);
    kpi.setLabel(label);
    kpi.setValue(value);
    kpi.setUnit(unit);
    kpi.setDelta(delta);
    kpi.setGoodWhen(goodWhen);
    kpi.setHint(hint);
    kpi.setExtra(extra);
    kpi.setTrend(trend);
    return kpi;
  }

  private MetricDeliveryDto.CycleBreakdown buildCycleBreakdown(List<DemandBO> demands,
      List<Bucket> buckets, List<String> labels) {
    List<Double> waitData = new ArrayList<>();
    List<Double> acceptData = new ArrayList<>();
    List<Double> devData = new ArrayList<>();
    for (Bucket bucket : buckets) {
      waitData.add(round1(mean(completedDemandValues(demands, bucket.start, bucket.end,
          this::waitDays))));
      acceptData.add(round1(mean(completedDemandValues(demands, bucket.start, bucket.end,
          this::acceptDays))));
      devData.add(round1(mean(completedDemandValues(demands, bucket.start, bucket.end,
          this::cycleTimeDays))));
    }
    MetricDeliveryDto.CycleBreakdown breakdown = new MetricDeliveryDto.CycleBreakdown();
    breakdown.setBuckets(labels);
    breakdown.setPhases(Arrays.asList(
        buildPhase("wait", "提出 → 接受", waitData),
        buildPhase("accept", "接受 → 开始研发", acceptData),
        buildPhase("dev", "开始研发 → 验收", devData)));
    return breakdown;
  }

  private MetricDeliveryDto.Phase buildPhase(String key, String name, List<Double> data) {
    MetricDeliveryDto.Phase phase = new MetricDeliveryDto.Phase();
    phase.setKey(key);
    phase.setName(name);
    phase.setData(data);
    return phase;
  }

  private MetricDeliveryDto.WipStatus buildWipStatus(List<DemandBO> demands) {
    Map<Integer, Integer> statusCount = new HashMap<>();
    for (DemandBO demand : demands) {
      if (Objects.isNull(demand.getStatus())) {
        continue;
      }
      statusCount.merge(demand.getStatus(), 1, Integer::sum);
    }
    int notHandle = statusCount.getOrDefault(DemandStatus.NOT_HANDLE.getType(), 0);
    int accepted = statusCount.getOrDefault(DemandStatus.ACCEPTED.getType(), 0);
    int working = statusCount.getOrDefault(DemandStatus.WORKING.getType(), 0);
    int waitTest = statusCount.getOrDefault(DemandStatus.WAIT_TEST.getType(), 0)
        + statusCount.getOrDefault(DemandStatus.PUBLISHED.getType(), 0);
    int acceptFailed = statusCount.getOrDefault(DemandStatus.ACCEPT_FAILED.getType(), 0);

    MetricDeliveryDto.WipStatus wipStatus = new MetricDeliveryDto.WipStatus();
    wipStatus.setItems(Arrays.asList(
        buildWipItem("notHandle", "未处理", notHandle),
        buildWipItem("accepted", "已接受", accepted),
        buildWipItem("working", "处理中", working),
        buildWipItem("waitTest", "待验收", waitTest),
        buildWipItem("acceptFailed", "验收未通过", acceptFailed)));
    wipStatus.setTotal(notHandle + accepted + working + waitTest + acceptFailed);
    return wipStatus;
  }

  private MetricDeliveryDto.WipItem buildWipItem(String key, String name, int value) {
    MetricDeliveryDto.WipItem item = new MetricDeliveryDto.WipItem();
    item.setKey(key);
    item.setName(name);
    item.setValue(value);
    return item;
  }

  private MetricDeliveryDto.FlowTrend buildFlowTrend(List<DemandBO> demands, List<Bucket> buckets,
      List<String> labels) {
    List<Double> throughput = new ArrayList<>();
    List<Double> leadTime = new ArrayList<>();
    List<Double> cycleTime = new ArrayList<>();
    for (Bucket bucket : buckets) {
      throughput.add(countCompletedDemands(demands, bucket.start, bucket.end));
      leadTime.add(round1(mean(completedDemandValues(demands, bucket.start, bucket.end,
          this::leadTimeDays))));
      cycleTime.add(round1(mean(completedDemandValues(demands, bucket.start, bucket.end,
          this::cycleTimeDays))));
    }
    MetricDeliveryDto.FlowTrend flowTrend = new MetricDeliveryDto.FlowTrend();
    flowTrend.setBuckets(labels);
    flowTrend.setSeries(Arrays.asList(
        buildSeries("throughput", "吞吐量", "个", throughput),
        buildSeries("leadTime", "前置时间", "天", leadTime),
        buildSeries("cycleTime", "交付周期", "天", cycleTime)));
    return flowTrend;
  }

  private MetricDeliveryDto.Series buildSeries(String key, String name, String unit,
      List<Double> data) {
    MetricDeliveryDto.Series series = new MetricDeliveryDto.Series();
    series.setKey(key);
    series.setName(name);
    series.setUnit(unit);
    series.setData(data);
    return series;
  }

  private List<MetricDeliveryDto.DemandType> buildDemandTypes(List<DemandBO> demands,
      Period period) {
    Map<String, MetricDeliveryDto.DemandType> typeMap = new LinkedHashMap<>();
    for (DemandBO demand : demands) {
      if (!isCompletedDemand(demand)) {
        continue;
      }
      long completion = completionTime(demand);
      if (completion < period.start || completion >= period.end) {
        continue;
      }
      String name = StringUtils.isBlank(demand.getCustomerValue()) ? UNCLASSIFIED_TYPE
          : demand.getCustomerValue().trim();
      MetricDeliveryDto.DemandType item = typeMap.get(name);
      if (Objects.isNull(item)) {
        item = new MetricDeliveryDto.DemandType();
        item.setName(name);
        item.setCount(0);
        item.setWorkload(0);
        typeMap.put(name, item);
      }
      item.setCount(item.getCount() + 1);
      item.setWorkload(item.getWorkload()
          + (Objects.isNull(demand.getWorkload()) ? 0 : demand.getWorkload()));
    }
    List<MetricDeliveryDto.DemandType> demandTypes = new ArrayList<>(typeMap.values());
    demandTypes.sort((left, right) -> {
      int countCompare = Integer.compare(right.getCount(), left.getCount());
      if (countCompare != 0) {
        return countCompare;
      }
      return StringUtils.defaultString(left.getName()).compareTo(
          StringUtils.defaultString(right.getName()));
    });
    return demandTypes;
  }

  private MetricQualityDto.BugTrend buildBugTrend(List<BugBO> bugs, List<Bucket> buckets) {
    List<Integer> newBugs = new ArrayList<>();
    List<Integer> closedBugs = new ArrayList<>();
    List<Integer> openBugs = new ArrayList<>();
    for (Bucket bucket : buckets) {
      int created = 0;
      int closed = 0;
      int open = 0;
      for (BugBO bug : bugs) {
        long create = positive(bug.getCreateTime());
        if (create <= 0) {
          continue;
        }
        if (create >= bucket.start && create < bucket.end) {
          created++;
        }
        boolean isClosed = Objects.equals(BugStatus.PUBLISHED.getType(), bug.getStatus());
        long close = bugCloseTime(bug);
        if (isClosed && close >= bucket.start && close < bucket.end) {
          closed++;
        }
        if (create < bucket.end && !(isClosed && close < bucket.end)) {
          open++;
        }
      }
      newBugs.add(created);
      closedBugs.add(closed);
      openBugs.add(open);
    }
    MetricQualityDto.BugTrend trend = new MetricQualityDto.BugTrend();
    trend.setBuckets(bucketLabels(buckets));
    trend.setNewBugs(newBugs);
    trend.setClosedBugs(closedBugs);
    trend.setOpenBugs(openBugs);
    return trend;
  }

  private List<MetricQualityDto.QualityMetric> buildQualityMetrics(List<BugBO> bugs,
      List<DemandBO> demands, Period period) {
    List<MetricQualityDto.QualityMetric> metrics = new ArrayList<>();

    double escapeRate = calcEscapeRate(bugs, period.start, period.end);
    double prevEscapeRate = calcEscapeRate(bugs, period.prevStart, period.start);
    metrics.add(buildQualityMetric("escapeRate", "缺陷逃逸率", escapeRate, "%",
        calcDelta(escapeRate, prevEscapeRate), GOOD_WHEN_DOWN, "生产环境发现 / 全部缺陷"));

    double reopenRate = calcReopenRate(bugs, period.start, period.end);
    double prevReopenRate = calcReopenRate(bugs, period.prevStart, period.start);
    metrics.add(buildQualityMetric("reopenRate", "缺陷重开率", reopenRate, "%",
        calcDelta(reopenRate, prevReopenRate), GOOD_WHEN_DOWN, "测试驳回 / 已流转缺陷"));

    double fixDuration = round1(mean(closedBugFixDays(bugs, period.start, period.end)));
    double prevFixDuration = round1(mean(closedBugFixDays(bugs, period.prevStart, period.start)));
    metrics.add(buildQualityMetric("fixDuration", "平均修复时长", fixDuration, "天",
        calcDelta(fixDuration, prevFixDuration), GOOD_WHEN_DOWN, "创建 → 测试通过"));

    double firstPassRate = calcFirstPassRate(demands, period.start, period.end);
    double prevFirstPassRate = calcFirstPassRate(demands, period.prevStart, period.start);
    metrics.add(buildQualityMetric("firstPassRate", "验收一次通过率", firstPassRate, "%",
        calcDelta(firstPassRate, prevFirstPassRate), GOOD_WHEN_UP, "未经「验收未通过」直接验收"));
    return metrics;
  }

  private MetricQualityDto.QualityMetric buildQualityMetric(String key, String label, double value,
      String unit, double delta, String goodWhen, String hint) {
    MetricQualityDto.QualityMetric metric = new MetricQualityDto.QualityMetric();
    metric.setKey(key);
    metric.setLabel(label);
    metric.setValue(value);
    metric.setUnit(unit);
    metric.setDelta(delta);
    metric.setGoodWhen(goodWhen);
    metric.setHint(hint);
    return metric;
  }

  private double calcEscapeRate(List<BugBO> bugs, long start, long end) {
    int created = 0;
    int prod = 0;
    for (BugBO bug : bugs) {
      long create = positive(bug.getCreateTime());
      if (create <= 0 || create < start || create >= end) {
        continue;
      }
      created++;
      if (isProdEnvironment(bug.getEnvironment())) {
        prod++;
      }
    }
    return created > 0 ? round1(prod * 100d / created) : 0d;
  }

  private double calcReopenRate(List<BugBO> bugs, long start, long end) {
    int flowed = 0;
    int rejected = 0;
    for (BugBO bug : bugs) {
      long create = positive(bug.getCreateTime());
      if (create <= 0 || create < start || create >= end) {
        continue;
      }
      if (!isBugFlowed(bug.getStatus())) {
        continue;
      }
      flowed++;
      if (Objects.equals(BugStatus.REJECT.getType(), bug.getStatus())) {
        rejected++;
      }
    }
    return flowed > 0 ? round1(rejected * 100d / flowed) : 0d;
  }

  private boolean isBugFlowed(Integer status) {
    return Objects.equals(status, BugStatus.WORKING.getType())
        || Objects.equals(status, BugStatus.TESTING.getType())
        || Objects.equals(status, BugStatus.REJECT.getType())
        || Objects.equals(status, BugStatus.PASS.getType())
        || Objects.equals(status, BugStatus.PUBLISHED.getType());
  }

  private List<Double> closedBugFixDays(List<BugBO> bugs, long start, long end) {
    List<Double> values = new ArrayList<>();
    for (BugBO bug : bugs) {
      Integer status = bug.getStatus();
      if (!Objects.equals(status, BugStatus.PASS.getType())
          && !Objects.equals(status, BugStatus.PUBLISHED.getType())) {
        continue;
      }
      long close = bugCloseTime(bug);
      if (close <= 0 || close < start || close >= end) {
        continue;
      }
      long create = positive(bug.getCreateTime());
      if (create <= 0) {
        continue;
      }
      values.add(Math.max(0d, (close - create) / (double) DAY_MS));
    }
    return values;
  }

  private double calcFirstPassRate(List<DemandBO> demands, long start, long end) {
    int passed = 0;
    int failed = 0;
    for (DemandBO demand : demands) {
      if (Objects.equals(demand.getStatus(), DemandStatus.ACCEPT_PASSED.getType())) {
        long completion = completionTime(demand);
        if (completion >= start && completion < end) {
          passed++;
        }
      } else if (Objects.equals(demand.getStatus(), DemandStatus.ACCEPT_FAILED.getType())) {
        long update = positive(demand.getUpdateTime());
        if (update > 0 && update >= start && update < end) {
          failed++;
        }
      }
    }
    int total = passed + failed;
    return total > 0 ? round1(passed * 100d / total) : 0d;
  }

  private List<MetricQualityDto.EnvItem> buildEnvDistribution(List<BugBO> bugs, Period period) {
    Map<String, Integer> counts = new LinkedHashMap<>();
    counts.put(ENV_PROD, 0);
    counts.put(ENV_STAGING, 0);
    counts.put(ENV_TEST, 0);
    counts.put(ENV_DEV, 0);
    for (BugBO bug : bugs) {
      long create = positive(bug.getCreateTime());
      if (create <= 0 || create < period.start || create >= period.end) {
        continue;
      }
      counts.merge(classifyEnv(bug.getEnvironment()), 1, Integer::sum);
    }
    List<MetricQualityDto.EnvItem> items = new ArrayList<>();
    counts.forEach((name, value) -> {
      MetricQualityDto.EnvItem item = new MetricQualityDto.EnvItem();
      item.setName(name);
      item.setValue(value);
      items.add(item);
    });
    return items;
  }

  private MetricStabilityDto.Health buildHealth(List<DemandBO> demands, List<BugBO> bugs) {
    long now = System.currentTimeMillis();
    double demandComplete = 0d;
    double overdue = 0d;
    if (!demands.isEmpty()) {
      int completed = 0;
      int overdueCount = 0;
      for (DemandBO demand : demands) {
        Integer status = demand.getStatus();
        if (Objects.equals(status, DemandStatus.ACCEPT_PASSED.getType())) {
          completed++;
          continue;
        }
        if (Objects.equals(status, DemandStatus.REFUSED.getType())) {
          continue;
        }
        long expectTime = positive(demand.getExpectTime());
        if (expectTime > 0 && now > expectTime) {
          overdueCount++;
        }
      }
      demandComplete = round1(completed * 100d / demands.size());
      overdue = round1(overdueCount * 100d / demands.size());
    }
    double bugComplete = 0d;
    if (!bugs.isEmpty()) {
      int completed = 0;
      for (BugBO bug : bugs) {
        if (Objects.equals(bug.getStatus(), BugStatus.PUBLISHED.getType())) {
          completed++;
        }
      }
      bugComplete = round1(completed * 100d / bugs.size());
    }
    int score = (int) Math.round(
        0.4 * demandComplete + 0.3 * bugComplete + 0.3 * (100 - overdue));
    List<MetricStabilityDto.HealthItem> composition = Arrays.asList(
        buildHealthItem("demandComplete", "需求完成率", demandComplete, null),
        buildHealthItem("bugComplete", "缺陷完成率", bugComplete, null),
        buildHealthItem("overdue", "需求逾期率", overdue, true));

    MetricStabilityDto.Health health = new MetricStabilityDto.Health();
    health.setScore(score);
    health.setComposition(composition);
    return health;
  }

  private MetricStabilityDto.HealthItem buildHealthItem(String key, String name, double value,
      Boolean reverse) {
    MetricStabilityDto.HealthItem item = new MetricStabilityDto.HealthItem();
    item.setKey(key);
    item.setName(name);
    item.setValue(value);
    item.setUnit("%");
    item.setReverse(reverse);
    return item;
  }

  private MetricEfficiencyDto.StageItem buildStage(String key, String name, double value) {
    MetricEfficiencyDto.StageItem stage = new MetricEfficiencyDto.StageItem();
    stage.setKey(key);
    stage.setName(name);
    stage.setValue(value);
    stage.setUnit("分钟");
    return stage;
  }

  private MetricRisksDto.RiskItem evaluateRisk(String type, String typeName, String id,
      String title, String spaceId, String statusName, String acceptorName, String proposerName,
      Long createTime, Long expectTime, boolean notHandle, long now) {
    long create = positive(createTime);
    int stayDays = create > 0 ? (int) Math.max(0L, (now - create) / DAY_MS) : 0;
    long expect = positive(expectTime);
    int overDays = 0;
    if (expect > 0 && now > expect) {
      overDays = (int) Math.ceil((now - expect) / (double) DAY_MS);
    }
    String rawOwner = StringUtils.isNotBlank(acceptorName) ? acceptorName
        : (StringUtils.isNotBlank(proposerName) ? proposerName : null);
    String risk;
    if (overDays > 0) {
      risk = RISK_OVERDUE;
    } else if (notHandle || StringUtils.isBlank(rawOwner)) {
      risk = RISK_BLOCKED;
    } else if (stayDays >= RISK_AGING_DAYS) {
      risk = RISK_AGING;
    } else {
      return null;
    }
    MetricRisksDto.RiskItem item = new MetricRisksDto.RiskItem();
    item.setId(id);
    item.setTitle(title);
    item.setType(type);
    item.setTypeName(typeName);
    item.setStatus(statusName);
    item.setOwner(StringUtils.isBlank(rawOwner) ? UNASSIGNED_OWNER : rawOwner);
    item.setStayDays(stayDays);
    item.setOverDays(overDays);
    item.setRisk(risk);
    item.setSpaceId(spaceId);
    item.setRiskName(buildRiskName(risk, stayDays, overDays));
    return item;
  }

  private String buildRiskName(String risk, int stayDays, int overDays) {
    if (RISK_OVERDUE.equals(risk)) {
      return "逾期 " + overDays + " 天";
    }
    if (RISK_BLOCKED.equals(risk)) {
      return "阻塞 " + stayDays + " 天";
    }
    return "滞留 " + stayDays + " 天";
  }

  private int riskOrder(String risk) {
    if (RISK_OVERDUE.equals(risk)) {
      return 0;
    }
    if (RISK_BLOCKED.equals(risk)) {
      return 1;
    }
    return 2;
  }

  private String statusNameOfDemand(Integer status) {
    DemandStatus demandStatus = DemandStatus.convertType(status);
    return Objects.isNull(demandStatus) ? "" : demandStatus.getDesc();
  }

  private String statusNameOfBug(Integer status) {
    BugStatus bugStatus = BugStatus.convertType(status);
    return Objects.isNull(bugStatus) ? "" : bugStatus.getDesc();
  }

  private Double waitDays(DemandBO demand) {
    long create = positive(demand.getCreateTime());
    long accept = positive(demand.getAcceptTime());
    if (create <= 0 || accept <= 0) {
      return null;
    }
    return Math.max(0d, (accept - create) / (double) DAY_MS);
  }

  private Double acceptDays(DemandBO demand) {
    long accept = positive(demand.getAcceptTime());
    long start = positive(demand.getStartTime());
    if (accept <= 0 || start <= 0) {
      return null;
    }
    return Math.max(0d, (start - accept) / (double) DAY_MS);
  }

  private Double leadTimeDays(DemandBO demand) {
    long create = positive(demand.getCreateTime());
    long complete = completionTime(demand);
    if (create <= 0 || complete <= 0) {
      return null;
    }
    return Math.max(0d, (complete - create) / (double) DAY_MS);
  }

  private Double cycleTimeDays(DemandBO demand) {
    long complete = completionTime(demand);
    long cycleStart = positive(demand.getStartTime());
    if (cycleStart <= 0) {
      cycleStart = positive(demand.getAcceptTime());
    }
    if (cycleStart <= 0) {
      cycleStart = positive(demand.getCreateTime());
    }
    if (cycleStart <= 0 || complete <= 0) {
      return null;
    }
    return Math.max(0d, (complete - cycleStart) / (double) DAY_MS);
  }

  private boolean isCompletedDemand(DemandBO demand) {
    return Objects.equals(DemandStatus.ACCEPT_PASSED.getType(), demand.getStatus());
  }

  private long completionTime(DemandBO demand) {
    long updateTime = positive(demand.getUpdateTime());
    return updateTime > 0 ? updateTime : positive(demand.getCreateTime());
  }

  private double countCompletedDemands(List<DemandBO> demands, long start, long end) {
    int count = 0;
    for (DemandBO demand : demands) {
      if (!isCompletedDemand(demand)) {
        continue;
      }
      long completion = completionTime(demand);
      if (completion < start || completion >= end) {
        continue;
      }
      count++;
    }
    return count;
  }

  private List<Double> completedDemandValues(List<DemandBO> demands, long start, long end,
      Function<DemandBO, Double> extractor) {
    List<Double> values = new ArrayList<>();
    for (DemandBO demand : demands) {
      if (!isCompletedDemand(demand)) {
        continue;
      }
      long completion = completionTime(demand);
      if (completion < start || completion >= end) {
        continue;
      }
      Double value = extractor.apply(demand);
      if (Objects.nonNull(value)) {
        values.add(value);
      }
    }
    return values;
  }

  private List<Double> bucketMeanTrend(List<DemandBO> demands, List<Bucket> buckets,
      Function<DemandBO, Double> extractor) {
    List<Double> trend = new ArrayList<>();
    for (Bucket bucket : buckets) {
      trend.add(round1(mean(completedDemandValues(demands, bucket.start, bucket.end, extractor))));
    }
    return trend;
  }

  private List<Double> closedProdBugHours(List<BugBO> bugs, long start, long end) {
    List<Double> values = new ArrayList<>();
    for (BugBO bug : bugs) {
      if (!Objects.equals(BugStatus.PUBLISHED.getType(), bug.getStatus())) {
        continue;
      }
      if (!isProdEnvironment(bug.getEnvironment())) {
        continue;
      }
      long closeTime = bugCloseTime(bug);
      if (closeTime <= 0 || closeTime < start || closeTime >= end) {
        continue;
      }
      long create = positive(bug.getCreateTime());
      if (create <= 0) {
        continue;
      }
      values.add(Math.max(0d, (closeTime - create) / (double) HOUR_MS));
    }
    return values;
  }

  private long bugCloseTime(BugBO bug) {
    long updateTime = positive(bug.getUpdateTime());
    return updateTime > 0 ? updateTime : positive(bug.getCreateTime());
  }

  private boolean isProdEnvironment(String environment) {
    if (StringUtils.isBlank(environment)) {
      return false;
    }
    String env = environment.trim().toLowerCase(Locale.ROOT);
    return env.contains("生产") || env.contains("线上") || env.contains("prod");
  }

  private String classifyEnv(String environment) {
    if (StringUtils.isBlank(environment)) {
      return ENV_DEV;
    }
    String env = environment.trim().toLowerCase(Locale.ROOT);
    if (env.contains("生产") || env.contains("线上") || env.contains("prod")) {
      return ENV_PROD;
    }
    if (env.contains("预发") || env.contains("stag") || env.contains("pre")) {
      return ENV_STAGING;
    }
    if (env.contains("测试") || env.contains("test") || env.contains("uat")) {
      return ENV_TEST;
    }
    return ENV_DEV;
  }

  private List<PipelineRunView> safeListRuns(long start, long end) {
    try {
      List<PipelineRunView> runs = pipelineReader.listPipelineRuns(start, end);
      return Objects.isNull(runs) ? Collections.emptyList() : runs;
    } catch (Exception e) {
      log.warn("load pipeline runs failed, start={}, end={}", start, end, e);
      return Collections.emptyList();
    }
  }

  private List<NodeFailureView> safeFailedNodes(long start, long end) {
    try {
      List<NodeFailureView> nodes = pipelineReader.countFailedNodes(start, end);
      return Objects.isNull(nodes) ? Collections.emptyList() : nodes;
    } catch (Exception e) {
      log.warn("load pipeline failure nodes failed, start={}, end={}", start, end, e);
      return Collections.emptyList();
    }
  }

  private MetricThresholdView loadThreshold() {
    try {
      MetricThresholdView threshold = thresholdReader.getMetricThreshold();
      return Objects.isNull(threshold) ? new MetricThresholdView() : threshold;
    } catch (Exception e) {
      log.warn("load metric threshold failed, fallback to default threshold", e);
      return new MetricThresholdView();
    }
  }

  private double thresholdValue(Double value, double defaultValue) {
    return Objects.isNull(value) ? defaultValue : value;
  }

  private List<PipelineRunView> runsBetween(List<PipelineRunView> runs, long start, long end) {
    List<PipelineRunView> result = new ArrayList<>();
    for (PipelineRunView run : runs) {
      long time = runTime(run);
      if (time >= start && time < end) {
        result.add(run);
      }
    }
    return result;
  }

  private List<PipelineRunView> prodRuns(List<PipelineRunView> runs, long start, long end) {
    List<PipelineRunView> result = new ArrayList<>();
    for (PipelineRunView run : runs) {
      if (!STAGE_PROD.equals(run.getStage())) {
        continue;
      }
      long time = runTime(run);
      if (time >= start && time < end) {
        result.add(run);
      }
    }
    return result;
  }

  private long runTime(PipelineRunView run) {
    long createTime = positive(run.getCreateTime());
    if (createTime > 0) {
      return createTime;
    }
    return positive(run.getStartTime());
  }

  private int countSuccess(List<PipelineRunView> runs) {
    int count = 0;
    for (PipelineRunView run : runs) {
      ProcessStatus status = ProcessStatus.exchange(run.getPipelineStatus());
      if (Objects.nonNull(status) && status.isSuccess()) {
        count++;
      }
    }
    return count;
  }

  private int countFailed(List<PipelineRunView> runs) {
    int count = 0;
    for (PipelineRunView run : runs) {
      ProcessStatus status = ProcessStatus.exchange(run.getPipelineStatus());
      if (Objects.nonNull(status) && status.isFailStatus()) {
        count++;
      }
    }
    return count;
  }

  private boolean isCompletedRun(PipelineRunView run) {
    ProcessStatus status = ProcessStatus.exchange(run.getPipelineStatus());
    return Objects.nonNull(status) && ProcessStatus.isCompleteStatus(status.getType());
  }

  private List<Double> runDurationsMinutes(List<PipelineRunView> runs) {
    List<Double> values = new ArrayList<>();
    for (PipelineRunView run : runs) {
      if (!isCompletedRun(run)) {
        continue;
      }
      if (Objects.isNull(run.getDuration()) || run.getDuration() < 0) {
        continue;
      }
      values.add(run.getDuration() / 60000d);
    }
    return values;
  }

  private double meanDurationMinutes(List<PipelineRunView> runs, Period period, String stageKey) {
    List<Double> values = new ArrayList<>();
    for (PipelineRunView run : runs) {
      if (!matchStage(run.getStage(), stageKey)) {
        continue;
      }
      long time = runTime(run);
      if (time < period.start || time >= period.end) {
        continue;
      }
      if (!isCompletedRun(run)) {
        continue;
      }
      if (Objects.isNull(run.getDuration()) || run.getDuration() < 0) {
        continue;
      }
      values.add(run.getDuration() / 60000d);
    }
    return round1(mean(values));
  }

  private boolean matchStage(String stage, String stageKey) {
    if (STAGE_DEV.equals(stageKey)) {
      return StringUtils.isBlank(stage) || STAGE_DEV.equals(stage);
    }
    return stageKey.equals(stage);
  }

  private List<DemandBO> filterDemands(String spaceId) {
    List<DemandBO> demands = demandRepository.getAllDemands();
    if (Objects.isNull(demands) || demands.isEmpty()) {
      return Collections.emptyList();
    }
    return demands.stream()
        .filter(Objects::nonNull)
        .filter(demand -> matchesSpace(spaceId, demand.getSpaceId()))
        .collect(Collectors.toList());
  }

  private List<BugBO> filterBugs(String spaceId) {
    List<BugBO> bugs = bugRepository.getAllBugs();
    if (Objects.isNull(bugs) || bugs.isEmpty()) {
      return Collections.emptyList();
    }
    return bugs.stream()
        .filter(Objects::nonNull)
        .filter(bug -> matchesSpace(spaceId, bug.getSpaceId()))
        .collect(Collectors.toList());
  }

  private boolean matchesSpace(String requestSpaceId, String targetSpaceId) {
    return StringUtils.isBlank(requestSpaceId) || requestSpaceId.equals(targetSpaceId);
  }

  private int normalizeDays(Integer days) {
    if (Objects.isNull(days) || days <= 0) {
      return DEFAULT_DAYS;
    }
    return Math.min(days, MAX_DAYS);
  }

  private Period buildPeriod(int days) {
    ZoneId zone = ZoneId.systemDefault();
    LocalDate today = LocalDate.now(zone);
    long end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
    long start = end - days * DAY_MS;
    long prevStart = start - days * DAY_MS;
    return new Period(prevStart, start, end, days, zone);
  }

  private List<Bucket> buildBuckets(Period period) {
    int step = period.days <= 7 ? 1 : 7;
    List<Bucket> buckets = new ArrayList<>();
    long cursorEnd = period.end;
    int remaining = period.days;
    while (remaining > 0) {
      int span = Math.min(step, remaining);
      long bucketStart = cursorEnd - span * DAY_MS;
      String label = Instant.ofEpochMilli(bucketStart).atZone(period.zone).toLocalDate()
          .format(BUCKET_LABEL_FORMATTER);
      buckets.add(new Bucket(bucketStart, cursorEnd, span, label));
      cursorEnd = bucketStart;
      remaining -= span;
    }
    Collections.reverse(buckets);
    return buckets;
  }

  private List<String> bucketLabels(List<Bucket> buckets) {
    return buckets.stream().map(bucket -> bucket.label).collect(Collectors.toList());
  }

  private double calcDelta(double current, double previous) {
    if (previous == 0d) {
      return 0d;
    }
    return round3((current - previous) / previous);
  }

  private double mean(List<Double> values) {
    if (Objects.isNull(values) || values.isEmpty()) {
      return 0d;
    }
    double sum = 0d;
    for (Double value : values) {
      sum += Objects.isNull(value) ? 0d : value;
    }
    return sum / values.size();
  }

  private double percentile85(List<Double> values) {
    if (Objects.isNull(values) || values.isEmpty()) {
      return 0d;
    }
    List<Double> sorted = new ArrayList<>(values);
    Collections.sort(sorted);
    int index = (int) Math.ceil(0.85 * sorted.size()) - 1;
    index = Math.max(0, Math.min(sorted.size() - 1, index));
    return sorted.get(index);
  }

  private double round1(double value) {
    return round(value, 1);
  }

  private double round3(double value) {
    return round(value, 3);
  }

  private double round(double value, int scale) {
    if (Double.isNaN(value) || Double.isInfinite(value)) {
      return 0d;
    }
    return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP).doubleValue();
  }

  private String formatNumber(double value) {
    return BigDecimal.valueOf(round3(value)).stripTrailingZeros().toPlainString();
  }

  private long positive(Long value) {
    return Objects.nonNull(value) && value > 0 ? value : 0L;
  }

  private static final class Period {

    private final long prevStart;
    private final long start;
    private final long end;
    private final int days;
    private final ZoneId zone;

    private Period(long prevStart, long start, long end, int days, ZoneId zone) {
      this.prevStart = prevStart;
      this.start = start;
      this.end = end;
      this.days = days;
      this.zone = zone;
    }
  }

  private static final class Bucket {

    private final long start;
    private final long end;
    private final int days;
    private final String label;

    private Bucket(long start, long end, int days, String label) {
      this.start = start;
      this.end = end;
      this.days = days;
      this.label = label;
    }
  }
}
