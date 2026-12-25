package com.zj.infrastructure.repository.pipeline;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.pipeline.PipelineDeploymentBO;
import com.zj.domain.repository.pipeline.IPipelineDeploymentCommandRepository;
import com.zj.infrastructure.entity.po.pipeline.PipelineDeployment;
import com.zj.infrastructure.mapper.pipeline.PipelineDeploymentMapper;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Objects;

/**
 * 环境部署记录仓储。
 *
 * @author guyuelan
 */
@Repository
public class PipelineDeploymentRepository extends
    ServiceImpl<PipelineDeploymentMapper, PipelineDeployment>
    implements IPipelineDeploymentCommandRepository {

  @Override
  public List<PipelineDeploymentBO> listDeployments(String serviceId, String stage,
      Integer status) {
    List<PipelineDeployment> deployments = list(Wrappers.lambdaQuery(PipelineDeployment.class)
        .eq(PipelineDeployment::getServiceId, serviceId)
        .eq(StringUtils.isNotBlank(stage), PipelineDeployment::getStage, stage)
        .eq(Objects.nonNull(status), PipelineDeployment::getStatus, status)
        .orderByDesc(PipelineDeployment::getDeployTime)
        .orderByDesc(PipelineDeployment::getId));
    return OrikaUtil.convertList(deployments, PipelineDeploymentBO.class);
  }

  @Override
  public List<PipelineDeploymentBO> getDeploymentsByArtifactId(String artifactId) {
    List<PipelineDeployment> deployments = list(Wrappers.lambdaQuery(PipelineDeployment.class)
        .eq(PipelineDeployment::getArtifactId, artifactId)
        .orderByDesc(PipelineDeployment::getDeployTime)
        .orderByDesc(PipelineDeployment::getId));
    return OrikaUtil.convertList(deployments, PipelineDeploymentBO.class);
  }

  @Override
  public List<PipelineDeploymentBO> getDeploymentsByHistoryId(String historyId) {
    List<PipelineDeployment> deployments = list(Wrappers.lambdaQuery(PipelineDeployment.class)
        .eq(PipelineDeployment::getHistoryId, historyId)
        .orderByDesc(PipelineDeployment::getDeployTime)
        .orderByDesc(PipelineDeployment::getId));
    return OrikaUtil.convertList(deployments, PipelineDeploymentBO.class);
  }

  @Override
  public PipelineDeploymentBO getDeployment(String deploymentId) {
    PipelineDeployment deployment = getOne(Wrappers.lambdaQuery(PipelineDeployment.class)
        .eq(PipelineDeployment::getDeploymentId, deploymentId));
    return Objects.isNull(deployment) ? null : OrikaUtil.convert(deployment, PipelineDeploymentBO.class);
  }

  @Override
  public PageSize<PipelineDeploymentBO> pageDeployments(String serviceId, String stage, int page,
      int size) {
    IPage<PipelineDeployment> deploymentPage = page(new Page<>(page, size),
        Wrappers.lambdaQuery(PipelineDeployment.class)
            .eq(PipelineDeployment::getServiceId, serviceId)
            .eq(StringUtils.isNotBlank(stage), PipelineDeployment::getStage, stage)
            .orderByDesc(PipelineDeployment::getDeployTime)
            .orderByDesc(PipelineDeployment::getId));
    PageSize<PipelineDeploymentBO> pageSize = new PageSize<>();
    pageSize.setTotal(deploymentPage.getTotal());
    pageSize.setData(OrikaUtil.convertList(deploymentPage.getRecords(), PipelineDeploymentBO.class));
    return pageSize;
  }

  @Override
  public boolean saveDeployment(PipelineDeploymentBO deploymentBO) {
    PipelineDeployment deployment = OrikaUtil.convert(deploymentBO, PipelineDeployment.class);
    long currentTime = System.currentTimeMillis();
    if (Objects.isNull(deployment.getCreateTime())) {
      deployment.setCreateTime(currentTime);
    }
    deployment.setUpdateTime(currentTime);
    return save(deployment);
  }

  @Override
  public boolean updateDeploymentStatus(String deploymentId, Integer status) {
    PipelineDeployment deployment = new PipelineDeployment();
    deployment.setStatus(status);
    deployment.setUpdateTime(System.currentTimeMillis());
    return update(deployment, Wrappers.lambdaUpdate(PipelineDeployment.class)
        .eq(PipelineDeployment::getDeploymentId, deploymentId));
  }

  @Override
  public boolean deleteDeployment(String deploymentId) {
    return remove(Wrappers.lambdaQuery(PipelineDeployment.class)
        .eq(PipelineDeployment::getDeploymentId, deploymentId));
  }
}
