package com.zj.master.dispatch.pipeline.intercept;

import com.zj.contract.model.pipeline.node.HttpContext;
import com.zj.contract.model.pipeline.node.RefreshContext;
import com.zj.contract.model.pipeline.node.RequestContext;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.contract.support.PlaceholderResolver;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.repository.pipeline.INodeRecordQueryRepository;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * v2 Action 定义的跨节点占位符拦截器：下发前用同一流水线历史中其它节点已提取的上下文，
 * 替换 HttpContext / RefreshContext 里残留的 ${key}。
 *
 * @author guyuelan
 */
@Component
public class ActionContextInterceptor implements INodeExecuteInterceptor {

  private static final int SORT_ORDER = 20;

  private final INodeRecordQueryRepository nodeRecordRepository;

  public ActionContextInterceptor(INodeRecordQueryRepository nodeRecordRepository) {
    this.nodeRecordRepository = nodeRecordRepository;
  }

  @Override
  public int sort() {
    return SORT_ORDER;
  }

  @Override
  public void beforeExecute(TaskNode taskNode) {
    RequestContext requestContext = taskNode.getRequestContext();
    if (!(requestContext instanceof HttpContext)) {
      return;
    }
    HttpContext httpContext = (HttpContext) requestContext;
    //仅 v2 定义组装的上下文（injectRecordId=false）启用跨节点占位符替换，旧 Action 行为保持不变
    if (!Boolean.FALSE.equals(httpContext.getInjectRecordId())) {
      return;
    }
    Map<String, Object> variables = collectContextVariables(taskNode);
    if (variables.isEmpty()) {
      return;
    }
    resolveHttpContext(httpContext, variables);
    resolveRefreshContext(taskNode.getRefreshContext(), variables);
  }

  private Map<String, Object> collectContextVariables(TaskNode taskNode) {
    if (Objects.isNull(taskNode.getHistoryId())) {
      return Collections.emptyMap();
    }
    List<NodeRecordBO> records = nodeRecordRepository.getRecordsByHistoryId(
        taskNode.getHistoryId());
    if (Objects.isNull(records) || records.isEmpty()) {
      return Collections.emptyMap();
    }
    Map<String, Object> variables = new LinkedHashMap<>();
    records.stream()
        .filter(Objects::nonNull)
        .filter(record -> Objects.nonNull(record.getPipelineContext())
            && !record.getPipelineContext().isEmpty())
        .filter(record -> !Objects.equals(record.getNodeId(), taskNode.getNodeId()))
        .sorted(Comparator.comparingLong(record -> Objects.isNull(record.getCreateTime())
            ? 0L : record.getCreateTime()))
        .forEach(record -> variables.putAll(record.getPipelineContext()));
    return variables;
  }

  private void resolveHttpContext(HttpContext context, Map<String, Object> variables) {
    context.setUrl(PlaceholderResolver.resolve(context.getUrl(), variables));
    context.setHeaders(resolveHeaders(context.getHeaders(), variables));
    context.setRawBody(PlaceholderResolver.resolve(context.getRawBody(), variables));
    context.setBody(resolveObjectMap(context.getBody(), variables));
    context.setParams(resolveObjectMap(context.getParams(), variables));
  }

  private void resolveRefreshContext(RefreshContext context, Map<String, Object> variables) {
    if (Objects.isNull(context)) {
      return;
    }
    context.setUrl(PlaceholderResolver.resolve(context.getUrl(), variables));
    context.setHeaders(resolveHeaders(context.getHeaders(), variables));
    context.setRawBody(PlaceholderResolver.resolve(context.getRawBody(), variables));
    context.setBody(resolveObjectMap(context.getBody(), variables));
  }

  private Map<String, String> resolveHeaders(Map<String, String> headers,
      Map<String, Object> variables) {
    if (Objects.isNull(headers) || headers.isEmpty()) {
      return headers;
    }
    Map<String, String> resolved = new LinkedHashMap<>();
    headers.forEach((name, value) -> resolved.put(name,
        PlaceholderResolver.resolve(value, variables)));
    return resolved;
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> resolveObjectMap(Map<String, Object> source,
      Map<String, Object> variables) {
    if (Objects.isNull(source) || source.isEmpty()) {
      return source;
    }
    Object resolved = PlaceholderResolver.resolveObject(source, variables);
    if (resolved instanceof Map) {
      return (Map<String, Object>) resolved;
    }
    return source;
  }
}
