package com.zj.infrastructure.repository.pipeline;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.pipeline.PipelineArtifactBO;
import com.zj.domain.repository.pipeline.IPipelineArtifactCommandRepository;
import com.zj.infrastructure.entity.po.pipeline.PipelineArtifact;
import com.zj.infrastructure.mapper.pipeline.PipelineArtifactMapper;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Repository;

import java.util.Objects;

/**
 * 不可变制品仓储。
 *
 * @author guyuelan
 */
@Repository
public class PipelineArtifactRepository extends
    ServiceImpl<PipelineArtifactMapper, PipelineArtifact>
    implements IPipelineArtifactCommandRepository {

  @Override
  public PageSize<PipelineArtifactBO> listArtifacts(String serviceId, String version, String type,
      Integer status, int page, int size) {
    IPage<PipelineArtifact> artifactPage = page(new Page<>(page, size),
        Wrappers.lambdaQuery(PipelineArtifact.class)
            .eq(PipelineArtifact::getServiceId, serviceId)
            .like(StringUtils.isNotBlank(version), PipelineArtifact::getVersion, version)
            .eq(StringUtils.isNotBlank(type), PipelineArtifact::getType, type)
            .eq(Objects.nonNull(status), PipelineArtifact::getStatus, status)
            .orderByDesc(PipelineArtifact::getCreateTime)
            .orderByDesc(PipelineArtifact::getId));
    PageSize<PipelineArtifactBO> pageSize = new PageSize<>();
    pageSize.setTotal(artifactPage.getTotal());
    pageSize.setData(OrikaUtil.convertList(artifactPage.getRecords(), PipelineArtifactBO.class));
    return pageSize;
  }

  @Override
  public PipelineArtifactBO getArtifact(String artifactId) {
    PipelineArtifact artifact = getOne(Wrappers.lambdaQuery(PipelineArtifact.class)
        .eq(PipelineArtifact::getArtifactId, artifactId));
    return Objects.isNull(artifact) ? null : OrikaUtil.convert(artifact, PipelineArtifactBO.class);
  }

  @Override
  public boolean saveArtifact(PipelineArtifactBO artifactBO) {
    PipelineArtifact artifact = OrikaUtil.convert(artifactBO, PipelineArtifact.class);
    long currentTime = System.currentTimeMillis();
    if (Objects.isNull(artifact.getCreateTime())) {
      artifact.setCreateTime(currentTime);
    }
    artifact.setUpdateTime(currentTime);
    return save(artifact);
  }

  @Override
  public boolean updateArtifactStatus(String artifactId, Integer status) {
    PipelineArtifact artifact = new PipelineArtifact();
    artifact.setStatus(status);
    artifact.setUpdateTime(System.currentTimeMillis());
    return update(artifact, Wrappers.lambdaUpdate(PipelineArtifact.class)
        .eq(PipelineArtifact::getArtifactId, artifactId));
  }
}
