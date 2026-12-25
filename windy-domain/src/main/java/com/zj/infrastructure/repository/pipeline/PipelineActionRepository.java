package com.zj.infrastructure.repository.pipeline;

import com.zj.contract.support.json.ContractJson;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.contract.model.pipeline.ActionDefinition;
import com.zj.contract.model.rpc.PageSize;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.pipeline.ActionParam;
import com.zj.domain.entity.bo.pipeline.HttpQueryConfig;
import com.zj.contract.model.pipeline.CompareParameter;
import com.zj.domain.entity.bo.pipeline.PipelineActionBO;
import com.zj.infrastructure.entity.po.pipeline.PipelineAction;
import com.zj.infrastructure.mapper.pipeline.PipelineActionMapper;
import com.zj.domain.repository.pipeline.IPipelineActionCommandRepository;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/5/15
 */
@Repository
public class PipelineActionRepository extends
        ServiceImpl<PipelineActionMapper, PipelineAction> implements IPipelineActionCommandRepository {

    @Override
    public Boolean createAction(PipelineActionBO actionDto) {
        PipelineAction pipelineAction = OrikaUtil.convert(actionDto, PipelineAction.class);
        long dateNow = System.currentTimeMillis();
        pipelineAction.setCreateTime(dateNow);
        pipelineAction.setUpdateTime(dateNow);
        fillLegacyColumns(actionDto, pipelineAction);
        pipelineAction.setDefinitionJson(ContractJson.write(actionDto.getDefinition()));
        pipelineAction.setDefinitionVersion(resolveDefinitionVersion(actionDto));
        return save(pipelineAction);
    }

    @Override
    public PipelineActionBO getAction(String actionId) {
        PipelineAction action = getOne(
                Wrappers.lambdaQuery(PipelineAction.class).eq(PipelineAction::getActionId, actionId));
        return Optional.ofNullable(action).map(this::convertActionBO).orElse(null);
    }

    @Override
    public Boolean updateAction(PipelineActionBO actionDto) {
        PipelineAction pipelineAction = convertPipelineAction(actionDto);
        LambdaUpdateWrapper<PipelineAction> wrapper = Wrappers.lambdaUpdate(PipelineAction.class)
                .eq(PipelineAction::getActionId, actionDto.getActionId());
        if (Objects.nonNull(actionDto.getDefinition())) {
            fillLegacyColumns(actionDto, pipelineAction);
            pipelineAction.setDefinitionJson(ContractJson.write(actionDto.getDefinition()));
            pipelineAction.setDefinitionVersion(2);
            //停用轮询或清空脚本后旧列也要显式置空，避免残留旧值
            wrapper.set(PipelineAction::getQueryUrl, pipelineAction.getQueryUrl())
                    .set(PipelineAction::getQueryExpression, pipelineAction.getQueryExpression())
                    .set(PipelineAction::getScript, pipelineAction.getScript());
            return update(pipelineAction, wrapper);
        }
        //MyBatis-Plus 默认忽略 null 字段，禁用轮询时需显式把 query_expression 置空
        if (Objects.isNull(actionDto.getLoopExpression())) {
            wrapper.set(PipelineAction::getQueryExpression, null);
        }
        return update(pipelineAction, wrapper);
    }

    @Override
    public Boolean actionsBindNode(String nodeId, List<String> actionIds) {
        PipelineAction pipelineAction = new PipelineAction();
        pipelineAction.setNodeId(nodeId);
        return update(pipelineAction,
                Wrappers.lambdaUpdate(PipelineAction.class).in(PipelineAction::getActionId, actionIds));
    }

    @Override
    public Boolean deleteAction(String actionId) {
        return remove(
                Wrappers.lambdaQuery(PipelineAction.class).eq(PipelineAction::getActionId, actionId));
    }

    @Override
    public PageSize<PipelineActionBO> getActions(Integer page, Integer size, String name) {
        LambdaQueryWrapper<PipelineAction> queryWrapper = Wrappers.lambdaQuery(PipelineAction.class)
                .orderByDesc(PipelineAction::getCreateTime);
        if (!StringUtils.isEmpty(name)) {
            queryWrapper.like(PipelineAction::getActionName, name);
        }
        IPage<PipelineAction> actionIPage = new Page<>(page, size);
        IPage<PipelineAction> queryPage = page(actionIPage, queryWrapper);
        PageSize<PipelineActionBO> pageSize = new PageSize<>();
        pageSize.setTotal(queryPage.getTotal());
        pageSize.setData(queryPage.getRecords().stream().map(action -> {
            PipelineActionBO actionBO = convertActionBO(action);
            //分页列表不需要完整定义，避免响应体过大
            actionBO.setDefinition(null);
            return actionBO;
        }).collect(Collectors.toList()));
        return pageSize;
    }

    @Override
    public List<PipelineActionBO> getActionsByNodeId(String nodeId) {
        List<PipelineAction> actions = list(Wrappers.lambdaQuery(PipelineAction.class).eq(PipelineAction::getNodeId, nodeId));
        return Optional.ofNullable(actions).map(actionList -> actionList.stream().map(this::convertActionBO)
                .collect(Collectors.toList())).orElseGet(ArrayList::new);
    }

    @Override
    public List<PipelineActionBO> getAllActions() {
        List<PipelineAction> actions = list(Wrappers.lambdaQuery(PipelineAction.class));
        return Optional.ofNullable(actions).map(actionList -> actionList.stream().map(this::convertActionBO)
                .collect(Collectors.toList())).orElseGet(ArrayList::new);
    }

    @Override
    public boolean batchDelete(List<String> actionIds) {
        if (CollectionUtils.isEmpty(actionIds)) {
            return false;
        }
        return remove(Wrappers.lambdaQuery(PipelineAction.class).in(PipelineAction::getActionId, actionIds));
    }

    private PipelineActionBO convertActionBO(PipelineAction action) {
        PipelineActionBO actionDto = OrikaUtil.convert(action, PipelineActionBO.class);
        actionDto.setHeaders(ContractJson.read(action.getHeaders(), new TypeReference<Map<String, String>>() {
        }));
        actionDto.setCompareResults(ContractJson.readList(action.getResult(), CompareParameter.class));
        fillParamDetail(action, actionDto);
        actionDto.setLoopExpression(ContractJson.read(action.getQueryExpression(), CompareParameter.class));
        fillDefinition(action, actionDto);
        return actionDto;
    }

    private static void fillDefinition(PipelineAction action, PipelineActionBO actionDto) {
        Integer version = Objects.isNull(action.getDefinitionVersion()) ? 1 : action.getDefinitionVersion();
        actionDto.setDefinitionVersion(version);
        if (StringUtils.hasText(action.getDefinitionJson())) {
            actionDto.setDefinition(ContractJson.read(action.getDefinitionJson(), ActionDefinition.class));
        }
    }

    private static Integer resolveDefinitionVersion(PipelineActionBO actionDto) {
        if (Objects.nonNull(actionDto.getDefinition())) {
            return 2;
        }
        return Objects.nonNull(actionDto.getDefinitionVersion()) ? actionDto.getDefinitionVersion() : 1;
    }

    /**
     * v2 定义落库时同步镜像旧列，保证老页面与老查询链路仍可读取 Action 摘要
     */
    private static void fillLegacyColumns(PipelineActionBO actionDto, PipelineAction pipelineAction) {
        ActionDefinition definition = actionDto.getDefinition();
        if (Objects.isNull(definition)) {
            pipelineAction.setHeaders(ContractJson.write(actionDto.getHeaders()));
            pipelineAction.setResult(ContractJson.write(actionDto.getCompareResults()));
            pipelineAction.setParamDetail(serializeParamDetail(actionDto));
            pipelineAction.setQueryExpression(ContractJson.write(actionDto.getLoopExpression()));
            return;
        }
        ActionDefinition.RequestConfig request = definition.getRequest();
        if (Objects.isNull(request)) {
            return;
        }
        pipelineAction.setActionUrl(request.getUrl());
        pipelineAction.setMethod(request.getMethod());
        pipelineAction.setBodyType(request.getBodyType());
        pipelineAction.setHeaders(ContractJson.write(toLegacyHeaders(request)));
        pipelineAction.setParamDetail(ContractJson.write(toLegacyParams(request)));
        pipelineAction.setResult(ContractJson.write(toLegacyCompareResults(definition)));
        ActionDefinition.PollConfig poll = request.getPoll();
        boolean pollEnabled = Objects.nonNull(poll) && Boolean.TRUE.equals(poll.getEnabled());
        pipelineAction.setQueryUrl(pollEnabled ? poll.getUrl() : null);
        pipelineAction.setQueryExpression(
                ContractJson.write(pollEnabled ? toLegacyLoopExpression(poll) : null));
        pipelineAction.setScript(
                Boolean.TRUE.equals(definition.getScriptEnabled()) ? definition.getScript() : null);
    }

    private static Map<String, String> toLegacyHeaders(ActionDefinition.RequestConfig request) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (Objects.isNull(request.getHeaders())) {
            return headers;
        }
        for (ActionDefinition.KeyValue kv : request.getHeaders()) {
            if (Objects.isNull(kv) || Boolean.FALSE.equals(kv.getEnabled())
                    || !StringUtils.hasText(kv.getName())) {
                continue;
            }
            headers.put(kv.getName().trim(), kv.getValue());
        }
        return headers;
    }

    private static List<ActionParam> toLegacyParams(ActionDefinition.RequestConfig request) {
        List<ActionParam> params = new ArrayList<>();
        addKeyValueParams(params, request.getPathParams(), "Path", false);
        addKeyValueParams(params, request.getQuery(), "Query", true);
        if (("form-data".equals(request.getBodyType())
                || "x-www-form-urlencoded".equals(request.getBodyType()))
                && Objects.nonNull(request.getFormFields())) {
            for (ActionDefinition.FormField field : request.getFormFields()) {
                if (Objects.isNull(field) || !StringUtils.hasText(field.getName())) {
                    continue;
                }
                ActionParam param = new ActionParam();
                param.setName(field.getName().trim());
                param.setDescription(field.getDesc());
                param.setValue(field.getValue());
                param.setType("String");
                param.setPosition("Body");
                params.add(param);
            }
        }
        return params;
    }

    private static void addKeyValueParams(List<ActionParam> params,
            List<ActionDefinition.KeyValue> keyValues, String position, boolean skipDisabled) {
        if (Objects.isNull(keyValues)) {
            return;
        }
        for (ActionDefinition.KeyValue kv : keyValues) {
            if (Objects.isNull(kv) || !StringUtils.hasText(kv.getName())) {
                continue;
            }
            if (skipDisabled && Boolean.FALSE.equals(kv.getEnabled())) {
                continue;
            }
            ActionParam param = new ActionParam();
            param.setName(kv.getName().trim());
            param.setDescription(kv.getDesc());
            param.setValue(kv.getValue());
            param.setPosition(position);
            params.add(param);
        }
    }

    private static List<CompareParameter> toLegacyCompareResults(ActionDefinition definition) {
        List<CompareParameter> compareResults = new ArrayList<>();
        if (Objects.isNull(definition.getAssertions())) {
            return compareResults;
        }
        for (ActionDefinition.AssertionDef assertion : definition.getAssertions()) {
            if (Objects.isNull(assertion) || !StringUtils.hasText(assertion.getCompareKey())) {
                continue;
            }
            compareResults.add(assertion.toCompareParameter());
        }
        return compareResults;
    }

    private static CompareParameter toLegacyLoopExpression(ActionDefinition.PollConfig poll) {
        CompareParameter loopExpression = new CompareParameter();
        loopExpression.setCompareKey(poll.getCompareKey());
        loopExpression.setDescription("轮询条件");
        loopExpression.setValueType(poll.getValueType());
        loopExpression.setOperator(poll.getOperator());
        loopExpression.setValue(poll.getValue());
        loopExpression.setShowCompare(true);
        return loopExpression;
    }

    private static PipelineAction convertPipelineAction(PipelineActionBO actionDto) {
        PipelineAction pipelineAction = OrikaUtil.convert(actionDto, PipelineAction.class);
        Optional.ofNullable(actionDto.getHeaders()).ifPresent(headers -> pipelineAction.setHeaders(ContractJson.write(headers)));
        Optional.ofNullable(actionDto.getLoopExpression()).ifPresent(loopExpression -> pipelineAction.setQueryExpression(ContractJson.write(loopExpression)));
        if (Objects.nonNull(actionDto.getParamList()) || Objects.nonNull(actionDto.getQueryConfig())) {
            pipelineAction.setParamDetail(serializeParamDetail(actionDto));
        }
        Optional.ofNullable(actionDto.getCompareResults()).ifPresent(compareResults -> pipelineAction.setResult(ContractJson.write(compareResults)));
        return pipelineAction;
    }

    /**
     * param_detail 历史存参数数组；新增状态查询请求配置后改为对象 {paramList, queryConfig}，
     * 读取时按根节点类型兼容两种结构，不新增数据库列
     */
    private static void fillParamDetail(PipelineAction action, PipelineActionBO actionDto) {
        String paramDetail = action.getParamDetail();
        JsonNode root = ContractJson.readTree(paramDetail);
        if (Objects.isNull(root) || root.isNull()) {
            return;
        }
        if (root.isArray()) {
            actionDto.setParamList(ContractJson.readList(paramDetail, ActionParam.class));
            return;
        }
        JsonNode paramNode = root.get("paramList");
        if (Objects.nonNull(paramNode) && !paramNode.isNull()) {
            actionDto.setParamList(ContractJson.convert(paramNode,
                new TypeReference<List<ActionParam>>() {}));
        }
        JsonNode queryNode = root.get("queryConfig");
        if (Objects.nonNull(queryNode) && !queryNode.isNull()) {
            actionDto.setQueryConfig(ContractJson.convert(queryNode, HttpQueryConfig.class));
        }
    }

    private static String serializeParamDetail(PipelineActionBO actionDto) {
        HttpQueryConfig queryConfig = actionDto.getQueryConfig();
        if (!hasQueryConfig(queryConfig)) {
            return ContractJson.write(actionDto.getParamList());
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("paramList", actionDto.getParamList());
        detail.put("queryConfig", queryConfig);
        return ContractJson.write(detail);
    }

    private static boolean hasQueryConfig(HttpQueryConfig queryConfig) {
        if (Objects.isNull(queryConfig)) {
            return false;
        }
        boolean hasParams = Objects.nonNull(queryConfig.getParamList())
            && !queryConfig.getParamList().isEmpty();
        return hasParams || StringUtils.hasText(queryConfig.getMethod())
            || StringUtils.hasText(queryConfig.getBodyType());
    }
}
