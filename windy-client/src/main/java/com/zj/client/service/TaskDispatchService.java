package com.zj.client.service;

import com.zj.contract.model.feature.exec.GenerateParam;
import com.zj.client.handler.feature.executor.IFeatureExecutor;
import com.zj.contract.model.feature.exec.FeatureExecuteParam;
import com.zj.client.handler.generate.MavenGenerator;
import com.zj.client.handler.pipeline.executer.ExecuteProxy;
import com.zj.client.handler.pipeline.executer.notify.NodeStatusQueryLooper;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.contract.model.dispatch.StopDispatch;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * @author guyuelan
 * @since 2023/5/15
 */
@Slf4j
@Service
public class TaskDispatchService {
  private final IFeatureExecutor featureExecutor;
  private final ExecuteProxy executeProxy;
  private final NodeStatusQueryLooper nodeStatusQueryLooper;
  private final MavenGenerator mavenGenerator;
  private final BuildProcessRegistry buildProcessRegistry;

  public TaskDispatchService(IFeatureExecutor featureExecutor, ExecuteProxy executeProxy,
      NodeStatusQueryLooper nodeStatusQueryLooper, MavenGenerator mavenGenerator,
      BuildProcessRegistry buildProcessRegistry) {
    this.featureExecutor = featureExecutor;
    this.executeProxy = executeProxy;
    this.nodeStatusQueryLooper = nodeStatusQueryLooper;
    this.mavenGenerator = mavenGenerator;
    this.buildProcessRegistry = buildProcessRegistry;
  }

  public boolean runFeature(FeatureExecuteParam featureParam) {
    featureExecutor.execute(featureParam);
    return true;
  }

  public boolean runPipeline(TaskNode taskNode) {
    executeProxy.runNode(taskNode);
    return true;
  }

  public boolean runGenerate(GenerateParam generate) {
    mavenGenerator.startGenerate(generate);
    return true;
  }

  public Boolean stopDispatch(StopDispatch stopDispatch) {
    log.info("receive stop message={}", stopDispatch.getTargetId());
    nodeStatusQueryLooper.stopPipeline(stopDispatch.getTargetId());
    //停止流水线时同步终止该流水线下仍在运行的构建子进程
    buildProcessRegistry.cancelPipeline(stopDispatch.getTargetId());
    return true;
  }
}
