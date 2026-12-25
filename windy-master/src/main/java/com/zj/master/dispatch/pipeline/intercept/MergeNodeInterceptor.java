package com.zj.master.dispatch.pipeline.intercept;

import com.zj.common.enums.ExecuteType;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.entity.bo.pipeline.PublishBindBO;
import com.zj.domain.entity.bo.service.MicroserviceBO;
import com.zj.domain.entity.enums.PipelineType;
import com.zj.domain.repository.pipeline.IPipelineNodeQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineQueryRepository;
import com.zj.domain.repository.pipeline.IPublishBindQueryRepository;
import com.zj.domain.repository.service.IMicroServiceQueryRepository;
import com.zj.contract.model.pipeline.node.MergeMasterContext;
import com.zj.contract.model.pipeline.PipelineConfig;
import com.zj.contract.model.pipeline.node.TaskNode;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 只处理代码合并的节点
 * @author guyuelan
 * @since 2023/6/29
 */
@Slf4j
@Component
public class MergeNodeInterceptor implements INodeExecuteInterceptor{
  public static final String TAG_NAME = "tagName";
  private final IPipelineNodeQueryRepository pipelineNodeRepository;
  private final IPublishBindQueryRepository publishBindRepository;
  private final IPipelineQueryRepository pipelineRepository;
  private final IMicroServiceQueryRepository microServiceRepository;

  public MergeNodeInterceptor(IPipelineNodeQueryRepository pipelineNodeRepository,
                              IPublishBindQueryRepository publishBindRepository, IPipelineQueryRepository pipelineRepository,
                              IMicroServiceQueryRepository microServiceRepository) {
    this.pipelineNodeRepository = pipelineNodeRepository;
    this.publishBindRepository = publishBindRepository;
    this.pipelineRepository = pipelineRepository;
    this.microServiceRepository = microServiceRepository;
  }

  @Override
  public int sort() {
    return 3;
  }

  @Override
  public void beforeExecute(TaskNode taskNode) {
    if (!Objects.equals(taskNode.getExecuteType(), ExecuteType.MERGE.name())) {
      return;
    }

    PipelineNodeBO pipelineNode = pipelineNodeRepository.getPipelineNode(taskNode.getNodeId());
    PipelineBO pipeline = pipelineRepository.getPipeline(pipelineNode.getPipelineId());
    List<PublishBindBO> servicePublishes = publishBindRepository.getServicePublishes(pipeline.getServiceId());
    List<String> branches;
    String messages;
    if (Objects.equals(pipeline.getPipelineType(), PipelineType.PUBLISH.getType())) {
      //主发布流水线消费待发布队列里的全部分支
      branches = servicePublishes.stream().map(PublishBindBO::getBranch).collect(Collectors.toList());
      messages = servicePublishes.stream().map(PublishBindBO::getMessage)
              .filter(StringUtils::isNotBlank).collect(Collectors.joining("\n"));
    } else {
      //阶段/自定义流水线合并本次运行指定的分支，不消费待发布队列
      String runBranch = taskNode.getBranch();
      branches = StringUtils.isBlank(runBranch) ? Collections.emptyList()
              : Collections.singletonList(runBranch);
      messages = servicePublishes.stream()
              .filter(publish -> Objects.equals(publish.getBranch(), runBranch))
              .map(PublishBindBO::getMessage).filter(StringUtils::isNotBlank)
              .collect(Collectors.joining("\n"));
    }
    if (branches.isEmpty()) {
      log.info("merge node has no branch to merge pipelineId={} nodeId={}",
              pipeline.getPipelineId(), taskNode.getNodeId());
    }
    MergeMasterContext requestContext = (MergeMasterContext) taskNode.getRequestContext();
    PipelineConfig pipelineConfig = pipeline.getPipelineConfig();
    if (Objects.nonNull(pipelineConfig) && MapUtils.isNotEmpty(pipelineConfig.getParamList())) {
      Object tagName = pipelineConfig.getParamList().get(TAG_NAME);
      if (Objects.nonNull(tagName) && StringUtils.isNotBlank(String.valueOf(tagName))) {
        requestContext.setTagName(String.valueOf(tagName));
      }
    }
    MicroserviceBO service = microServiceRepository.queryServiceDetail(pipeline.getServiceId());
    requestContext.setMainBranch(service.getServiceConfig().getServiceContext().getMainBranch());
    requestContext.setBranches(branches);
    requestContext.setMessage(messages);
    taskNode.setRequestContext(requestContext);
  }
}
