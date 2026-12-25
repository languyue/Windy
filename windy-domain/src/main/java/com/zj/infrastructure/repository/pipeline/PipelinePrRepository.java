package com.zj.infrastructure.repository.pipeline;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.pipeline.PipelinePrBO;
import com.zj.domain.repository.pipeline.IPipelinePrCommandRepository;
import com.zj.infrastructure.entity.po.pipeline.PipelinePr;
import com.zj.infrastructure.mapper.pipeline.PipelinePrMapper;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Repository;

/**
 * PR发布记录仓储实现。
 *
 * @author guyuelan
 */
@Repository
public class PipelinePrRepository extends ServiceImpl<PipelinePrMapper, PipelinePr>
    implements IPipelinePrCommandRepository {

  @Override
  public PipelinePrBO getPr(String prId) {
    if (StringUtils.isBlank(prId)) {
      return null;
    }
    PipelinePr pr = getOne(Wrappers.lambdaQuery(PipelinePr.class).eq(PipelinePr::getPrId, prId));
    return Objects.isNull(pr) ? null : OrikaUtil.convert(pr, PipelinePrBO.class);
  }

  @Override
  public PipelinePrBO getPrByPlatformPr(String platform, String repoFullName, Integer prNumber) {
    if (StringUtils.isBlank(platform) || StringUtils.isBlank(repoFullName)
        || Objects.isNull(prNumber)) {
      return null;
    }
    PipelinePr pr = getOne(Wrappers.lambdaQuery(PipelinePr.class)
        .eq(PipelinePr::getPlatform, platform)
        .eq(PipelinePr::getRepoFullName, repoFullName)
        .eq(PipelinePr::getPrNumber, prNumber));
    return Objects.isNull(pr) ? null : OrikaUtil.convert(pr, PipelinePrBO.class);
  }

  @Override
  public List<PipelinePrBO> listPrsByService(String serviceId, String state) {
    if (StringUtils.isBlank(serviceId)) {
      return Collections.emptyList();
    }
    List<PipelinePr> prs = list(Wrappers.lambdaQuery(PipelinePr.class)
        .eq(PipelinePr::getServiceId, serviceId)
        .eq(StringUtils.isNotBlank(state), PipelinePr::getState, state)
        .orderByDesc(PipelinePr::getCreateTime));
    if (CollectionUtils.isEmpty(prs)) {
      return Collections.emptyList();
    }
    return OrikaUtil.convertList(prs, PipelinePrBO.class);
  }

  @Override
  public List<PipelinePrBO> listPrsByHistoryId(String pipelineHistoryId) {
    if (StringUtils.isBlank(pipelineHistoryId)) {
      return Collections.emptyList();
    }
    List<PipelinePr> prs = list(Wrappers.lambdaQuery(PipelinePr.class)
        .eq(PipelinePr::getPipelineHistoryId, pipelineHistoryId)
        .orderByDesc(PipelinePr::getCreateTime));
    if (CollectionUtils.isEmpty(prs)) {
      return Collections.emptyList();
    }
    return OrikaUtil.convertList(prs, PipelinePrBO.class);
  }

  @Override
  public List<PipelinePrBO> listOpenPrsByRepoAndSourceBranch(String platform, String repoFullName,
      String sourceBranch) {
    if (StringUtils.isBlank(platform) || StringUtils.isBlank(repoFullName)
        || StringUtils.isBlank(sourceBranch)) {
      return Collections.emptyList();
    }
    List<PipelinePr> prs = list(Wrappers.lambdaQuery(PipelinePr.class)
        .eq(PipelinePr::getPlatform, platform)
        .eq(PipelinePr::getRepoFullName, repoFullName)
        .eq(PipelinePr::getSourceBranch, sourceBranch)
        .eq(PipelinePr::getState, PipelinePrBO.STATE_OPEN)
        .orderByDesc(PipelinePr::getCreateTime));
    if (CollectionUtils.isEmpty(prs)) {
      return Collections.emptyList();
    }
    return OrikaUtil.convertList(prs, PipelinePrBO.class);
  }

  @Override
  public boolean savePr(PipelinePrBO pr) {
    if (Objects.isNull(pr) || StringUtils.isBlank(pr.getPrId())) {
      return false;
    }
    PipelinePr record = OrikaUtil.convert(pr, PipelinePr.class);
    long dateNow = System.currentTimeMillis();
    record.setCreateTime(dateNow);
    record.setUpdateTime(dateNow);
    return save(record);
  }

  @Override
  public boolean updatePr(PipelinePrBO pr) {
    if (Objects.isNull(pr) || StringUtils.isBlank(pr.getPrId())) {
      return false;
    }
    PipelinePr record = OrikaUtil.convert(pr, PipelinePr.class);
    record.setUpdateTime(System.currentTimeMillis());
    return update(record,
        Wrappers.lambdaUpdate(PipelinePr.class).eq(PipelinePr::getPrId, pr.getPrId()));
  }
}
