package com.zj.infrastructure.repository.pipeline;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.contract.support.json.ContractJson;
import com.zj.domain.entity.bo.pipeline.NodeParamOverride;
import com.zj.domain.entity.bo.pipeline.PipelineServiceBindingBO;
import com.zj.domain.repository.pipeline.IPipelineServiceBindingCommandRepository;
import com.zj.infrastructure.entity.po.pipeline.PipelineServiceBinding;
import com.zj.infrastructure.mapper.pipeline.PipelineServiceBindingMapper;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Repository;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 服务阶段绑定仓储。
 *
 * <p>nodeParams 以 JSON 存在单列里，整存整取；读取时按 stageId 过滤掉不属于当前流水线的条目，
 * 避免流水线编排调整后残留的无效参数影响运行。</p>
 *
 * @author guyuelan
 */
@Repository
public class PipelineServiceBindingRepository
    extends ServiceImpl<PipelineServiceBindingMapper, PipelineServiceBinding>
    implements IPipelineServiceBindingCommandRepository {

  @Override
  public List<PipelineServiceBindingBO> getServiceBindings(String serviceId) {
    List<PipelineServiceBinding> bindings = list(Wrappers.lambdaQuery(PipelineServiceBinding.class)
        .eq(PipelineServiceBinding::getServiceId, serviceId));
    if (CollectionUtils.isEmpty(bindings)) {
      return Collections.emptyList();
    }
    return bindings.stream().map(this::convertBinding).collect(Collectors.toList());
  }

  @Override
  public PipelineServiceBindingBO getBinding(String serviceId, String stage) {
    return convertBinding(getOne(Wrappers.lambdaQuery(PipelineServiceBinding.class)
        .eq(PipelineServiceBinding::getServiceId, serviceId)
        .eq(PipelineServiceBinding::getStage, stage)));
  }

  @Override
  public PipelineServiceBindingBO getBindingByPipelineId(String pipelineId) {
    List<PipelineServiceBinding> bindings = list(Wrappers.lambdaQuery(PipelineServiceBinding.class)
        .eq(PipelineServiceBinding::getPipelineId, pipelineId));
    if (CollectionUtils.isEmpty(bindings)) {
      return null;
    }
    return convertBinding(bindings.get(0));
  }

  @Override
  public List<PipelineServiceBindingBO> getBindingsByStage(String stage) {
    List<PipelineServiceBinding> bindings = list(Wrappers.lambdaQuery(PipelineServiceBinding.class)
        .eq(PipelineServiceBinding::getStage, stage));
    if (CollectionUtils.isEmpty(bindings)) {
      return Collections.emptyList();
    }
    return bindings.stream().map(this::convertBinding).collect(Collectors.toList());
  }

  @Override
  public boolean saveBinding(PipelineServiceBindingBO binding) {
    PipelineServiceBinding pipelineServiceBinding = convertPipelineServiceBinding(binding);
    long currentTime = System.currentTimeMillis();
    PipelineServiceBinding existBinding = getOne(Wrappers.lambdaQuery(PipelineServiceBinding.class)
        .eq(PipelineServiceBinding::getServiceId, binding.getServiceId())
        .eq(PipelineServiceBinding::getStage, binding.getStage()));
    if (Objects.isNull(existBinding)) {
      pipelineServiceBinding.setCreateTime(currentTime);
      pipelineServiceBinding.setUpdateTime(currentTime);
      return save(pipelineServiceBinding);
    }
    pipelineServiceBinding.setId(existBinding.getId());
    pipelineServiceBinding.setUpdateTime(currentTime);
    return updateById(pipelineServiceBinding);
  }

  @Override
  public boolean deleteByPipelineId(String pipelineId) {
    return remove(Wrappers.lambdaQuery(PipelineServiceBinding.class)
        .eq(PipelineServiceBinding::getPipelineId, pipelineId));
  }

  private PipelineServiceBinding convertPipelineServiceBinding(PipelineServiceBindingBO binding) {
    PipelineServiceBinding pipelineServiceBinding = new PipelineServiceBinding();
    pipelineServiceBinding.setServiceId(binding.getServiceId());
    pipelineServiceBinding.setStage(binding.getStage());
    pipelineServiceBinding.setPipelineId(binding.getPipelineId());
    if (Objects.nonNull(binding.getNodeParams())) {
      pipelineServiceBinding.setNodeParams(ContractJson.write(binding.getNodeParams()));
    }
    return pipelineServiceBinding;
  }

  private PipelineServiceBindingBO convertBinding(PipelineServiceBinding binding) {
    if (Objects.isNull(binding)) {
      return null;
    }
    PipelineServiceBindingBO bindingBO = new PipelineServiceBindingBO();
    bindingBO.setServiceId(binding.getServiceId());
    bindingBO.setStage(binding.getStage());
    bindingBO.setPipelineId(binding.getPipelineId());
    bindingBO.setCreateTime(binding.getCreateTime());
    bindingBO.setUpdateTime(binding.getUpdateTime());
    bindingBO.setNodeParams(readNodeParams(binding.getNodeParams()));
    return bindingBO;
  }

  private List<NodeParamOverride> readNodeParams(String nodeParams) {
    if (StringUtils.isBlank(nodeParams)) {
      return Collections.emptyList();
    }
    List<NodeParamOverride> params = ContractJson.readList(nodeParams, NodeParamOverride.class);
    return CollectionUtils.isEmpty(params) ? Collections.emptyList() : params;
  }
}
