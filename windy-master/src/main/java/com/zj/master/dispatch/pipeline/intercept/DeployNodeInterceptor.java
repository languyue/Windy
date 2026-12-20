package com.zj.master.dispatch.pipeline.intercept;

import com.zj.common.entity.WindyConstants;
import com.zj.common.enums.ExecuteType;
import com.zj.common.utils.SecretCipher;
import com.zj.contract.model.pipeline.DeployParams;
import com.zj.contract.model.pipeline.K8SAccessParams;
import com.zj.contract.model.pipeline.SSHParams;
import com.zj.contract.model.pipeline.ServiceConfig;
import com.zj.contract.model.pipeline.ServiceContext;
import com.zj.contract.model.pipeline.node.DeployContext;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.log.DispatchLogBO;
import com.zj.domain.entity.bo.log.SubDispatchLogBO;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.entity.bo.pipeline.PipelineArtifactBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.service.DeployEnvironmentBO;
import com.zj.domain.entity.bo.service.EnvironmentPortBO;
import com.zj.domain.entity.bo.service.EnvironmentVariableBO;
import com.zj.domain.entity.bo.service.MicroserviceBO;
import com.zj.domain.entity.enums.EnvCategory;
import com.zj.domain.entity.enums.EnvStatus;
import com.zj.domain.entity.enums.EnvType;
import com.zj.domain.entity.vo.GenerateMavenConfigDto;
import com.zj.domain.repository.log.IDispatchLogQueryRepository;
import com.zj.domain.repository.log.ISubDispatchLogQueryRepository;
import com.zj.domain.repository.pipeline.INodeRecordQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineArtifactQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineHistoryQueryRepository;
import com.zj.domain.repository.pipeline.ISystemConfigQueryRepository;
import com.zj.domain.repository.service.IEnvironmentPortCommandRepository;
import com.zj.domain.repository.service.IEnvironmentQueryRepository;
import com.zj.domain.repository.service.IEnvironmentVariableQueryRepository;
import com.zj.domain.repository.service.IMicroServiceQueryRepository;
import com.zj.domain.service.service.EnvironmentDomainService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 部署节点前置处理
 *
 * @author guyuelan
 * @since 2023/6/15
 */
@Slf4j
@Component
public class DeployNodeInterceptor implements INodeExecuteInterceptor {
    /**
     * 部署参数中环境变量的占位符，形如 ${env.KEY}
     */
    private static final Pattern ENV_PLACEHOLDER_PATTERN = Pattern.compile("\\$\\{env\\.([A-Za-z0-9_]+)\\}");

    private final ISubDispatchLogQueryRepository subDispatchLogRepository;
    private final IEnvironmentQueryRepository environmentRepository;
    private final IDispatchLogQueryRepository dispatchLogRepository;
    private final INodeRecordQueryRepository nodeRecordRepository;
    private final IMicroServiceQueryRepository microServiceRepository;
    private final IPipelineHistoryQueryRepository pipelineHistoryRepository;
    private final IPipelineArtifactQueryRepository artifactRepository;
    private final ISystemConfigQueryRepository systemConfigRepository;
    private final IEnvironmentVariableQueryRepository environmentVariableRepository;
    private final IEnvironmentPortCommandRepository environmentPortRepository;
    private final EnvironmentDomainService environmentDomainService;

    public DeployNodeInterceptor(ISubDispatchLogQueryRepository subDispatchLogRepository,
                                 IEnvironmentQueryRepository environmentRepository,
                                 IDispatchLogQueryRepository dispatchLogRepository,
                                 INodeRecordQueryRepository nodeRecordRepository,
                                 IMicroServiceQueryRepository microServiceRepository,
                                 IPipelineHistoryQueryRepository pipelineHistoryRepository,
                                 IPipelineArtifactQueryRepository artifactRepository,
                                 ISystemConfigQueryRepository systemConfigRepository,
                                 IEnvironmentVariableQueryRepository environmentVariableRepository,
                                 IEnvironmentPortCommandRepository environmentPortRepository,
                                 EnvironmentDomainService environmentDomainService) {
        this.subDispatchLogRepository = subDispatchLogRepository;
        this.environmentRepository = environmentRepository;
        this.dispatchLogRepository = dispatchLogRepository;
        this.nodeRecordRepository = nodeRecordRepository;
        this.microServiceRepository = microServiceRepository;
        this.pipelineHistoryRepository = pipelineHistoryRepository;
        this.artifactRepository = artifactRepository;
        this.systemConfigRepository = systemConfigRepository;
        this.environmentVariableRepository = environmentVariableRepository;
        this.environmentPortRepository = environmentPortRepository;
        this.environmentDomainService = environmentDomainService;
    }

    @Override
    public int sort() {
        return 4;
    }

    @Override
    public void beforeExecute(TaskNode taskNode) {
        //部署节点运行需要知道之前构建节点在哪里， 否则在JAR部署场景就会出现找不到文件的问题
        if (!Objects.equals(taskNode.getExecuteType(), ExecuteType.DEPLOY.name())) {
            return;
        }
        List<SubDispatchLogBO> subLogs = subDispatchLogRepository.getSubLogByLogId(taskNode.getLogId());
        Optional<SubDispatchLogBO> optional = subLogs.stream()
                .filter(subLog -> Objects.equals(subLog.getExecuteType(), ExecuteType.BUILD.name()))
                .findFirst();
        DeployContext deployContext = (DeployContext) taskNode.getRequestContext();
        if (optional.isPresent()) {
            SubDispatchLogBO subDispatchLogBO = optional.get();
            wrapBuildContext(subDispatchLogBO, deployContext);

            //固定回到构建节点所在的 client 执行，保证构建产物在本节点可见
            taskNode.setSingleClientIp(subDispatchLogBO.getClientIp());
            taskNode.setRequestSingle(true);
        } else {
            //无构建节点时走不可变制品路径，由client自行下载并校验制品
            wrapArtifactContext(taskNode, deployContext);
        }

        String envId = deployContext.getEnvId();
        if (isBlank(envId)) {
            throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
        }
        DeployEnvironmentBO deployEnvironment = environmentRepository.getEnvironment(envId);
        if (Objects.isNull(deployEnvironment)) {
            throw new ApiException(ErrorCode.ENVIRONMENT_NOT_EXIST);
        }
        checkDeployable(deployEnvironment);
        DeployParams deployParams = getDeployParams(taskNode.getServiceId(), deployEnvironment, deployContext.getImageName());
        deployParams.setEnvCode(deployEnvironment.getEnvCode());
        ServiceContext serviceContext = deployParams.getServiceConfig().getServiceContext();
        Integer serverPort = Objects.nonNull(serviceContext) ? serviceContext.getServicePort() : null;
        if (isSshProjectEnv(deployEnvironment)) {
            // SSH 项目环境与基线共用主机，按环境+服务分配独立端口，重部署复用
            Integer allocatedPort = allocateProjectPort(deployEnvironment, taskNode.getServiceId());
            serverPort = allocatedPort;
            if (Objects.nonNull(serviceContext)) {
                serviceContext.setServicePort(allocatedPort);
            }
        }
        Map<String, String> envVars = buildEnvVars(deployEnvironment, taskNode.getServiceId(), serverPort);
        deployParams.setEnvVars(envVars);
        resolveDeployParamsPlaceholder(deployParams.getServiceConfig(), envVars);
        deployContext.setParams(deployParams);
        deployContext.setDeployType(deployEnvironment.getEnvType());
        deployContext.setServerPort(serverPort);
        taskNode.setRequestContext(deployContext);
    }

    public DeployParams getDeployParams(String serviceId, DeployEnvironmentBO environment, String imageName) {
        if (isBlank(serviceId)) {
            throw new IllegalArgumentException("部署节点缺少执行服务ID");
        }
        DeployParams deployParams = new DeployParams();
        if (Objects.equals(environment.getEnvType(), EnvType.K8S.getType())) {
            deployParams.setK8SAccessParams((K8SAccessParams) environment.getAccessParams());
        }

        if (Objects.equals(environment.getEnvType(), EnvType.SSH.getType())) {
            deployParams.setSshParams((SSHParams) environment.getAccessParams());
        }

        MicroserviceBO serviceDetail = microServiceRepository.queryServiceDetail(serviceId);
        if (Objects.isNull(serviceDetail) || Objects.isNull(serviceDetail.getServiceConfig())) {
            throw new IllegalArgumentException("部署节点查询服务配置失败 serviceId=" + serviceId);
        }
        ServiceConfig serviceConfig = serviceDetail.getServiceConfig();
        serviceConfig.setImageName(imageName);
        deployParams.setServiceConfig(serviceConfig);
        return deployParams;
    }

    private void checkDeployable(DeployEnvironmentBO environment) {
        if (Objects.equals(environment.getEnvStatus(), EnvStatus.ARCHIVED.getType())) {
            throw new ApiException(ErrorCode.ENVIRONMENT_ARCHIVED);
        }
        if (!Objects.equals(environment.getEnvStatus(), EnvStatus.ACTIVE.getType())) {
            throw new ApiException(ErrorCode.ENVIRONMENT_STATUS_INVALID);
        }
    }

    private boolean isSshProjectEnv(DeployEnvironmentBO environment) {
        return Objects.equals(environment.getEnvCategory(), EnvCategory.PROJECT.getType())
                && Objects.equals(environment.getEnvType(), EnvType.SSH.getType());
    }

    /**
     * 分配 SSH 项目环境端口：已分配则复用，否则在端口段内取最小空闲端口并落库
     */
    private synchronized Integer allocateProjectPort(DeployEnvironmentBO environment, String serviceId) {
        EnvironmentPortBO existing = environmentPortRepository.getPort(environment.getEnvId(), serviceId);
        if (Objects.nonNull(existing) && Objects.nonNull(existing.getPort())) {
            return existing.getPort();
        }
        if (!(environment.getAccessParams() instanceof SSHParams)) {
            throw new ApiException(ErrorCode.ENVIRONMENT_SSH_PORT_RANGE_REQUIRED);
        }
        SSHParams sshParams = (SSHParams) environment.getAccessParams();
        if (isBlank(sshParams.getPortRange())) {
            throw new ApiException(ErrorCode.ENVIRONMENT_SSH_PORT_RANGE_REQUIRED);
        }
        int[] portRange = environmentDomainService.parsePortRange(sshParams.getPortRange());
        if (Objects.isNull(portRange)) {
            throw new ApiException(ErrorCode.ENVIRONMENT_PORT_RANGE_INVALID);
        }
        Set<Integer> usedPorts = new HashSet<>();
        List<EnvironmentPortBO> allocated = environmentPortRepository.getPortsByEnvId(environment.getEnvId());
        if (Objects.nonNull(allocated)) {
            allocated.stream().filter(Objects::nonNull).map(EnvironmentPortBO::getPort)
                    .filter(Objects::nonNull).forEach(usedPorts::add);
        }
        for (int port = portRange[0]; port <= portRange[1]; port++) {
            if (usedPorts.contains(port)) {
                continue;
            }
            long now = System.currentTimeMillis();
            EnvironmentPortBO allocation = new EnvironmentPortBO();
            allocation.setEnvId(environment.getEnvId());
            allocation.setServiceId(serviceId);
            allocation.setPort(port);
            allocation.setCreateTime(now);
            allocation.setUpdateTime(now);
            environmentPortRepository.savePort(allocation);
            log.info("allocate ssh project env port envId={} serviceId={} port={}",
                    environment.getEnvId(), serviceId, port);
            return port;
        }
        throw new ApiException(ErrorCode.ENVIRONMENT_PORT_EXHAUSTED);
    }

    /**
     * 部署注入的环境变量：项目环境继承基线变量并允许覆盖，敏感值解密后下发给执行器
     */
    private Map<String, String> buildEnvVars(DeployEnvironmentBO environment, String serviceId,
                                             Integer serverPort) {
        Map<String, String> envVars = new LinkedHashMap<>();
        if (Objects.equals(environment.getEnvCategory(), EnvCategory.PROJECT.getType())
                && !isBlank(environment.getBaselineEnvId())) {
            DeployEnvironmentBO baseline = environmentRepository.getEnvironment(environment.getBaselineEnvId());
            if (Objects.nonNull(baseline)) {
                putEnvironmentVariables(envVars,
                        environmentVariableRepository.getVariablesByEnvId(baseline.getEnvId()));
            }
        }
        putEnvironmentVariables(envVars,
                environmentVariableRepository.getVariablesByEnvId(environment.getEnvId()));
        // 内置变量统一 WINDY_ 前缀，保留字不允许被用户变量覆盖
        putSystemVariable(envVars, "WINDY_ENV_ID", environment.getEnvId());
        putSystemVariable(envVars, "WINDY_ENV_CODE", environment.getEnvCode());
        putSystemVariable(envVars, "WINDY_ENV_NAME", environment.getEnvName());
        putSystemVariable(envVars, "WINDY_SERVICE_ID", serviceId);
        if (Objects.nonNull(serverPort)) {
            putSystemVariable(envVars, "WINDY_PORT", String.valueOf(serverPort));
        }
        return envVars;
    }

    private void putEnvironmentVariables(Map<String, String> envVars,
                                         List<EnvironmentVariableBO> variables) {
        if (Objects.isNull(variables)) {
            return;
        }
        for (EnvironmentVariableBO variable : variables) {
            if (Objects.isNull(variable) || isBlank(variable.getVarKey())) {
                continue;
            }
            String value = variable.getVarValue();
            if (Objects.equals(variable.getIsSecret(), 1)) {
                value = SecretCipher.decrypt(value);
            }
            envVars.put(variable.getVarKey().trim(), value == null ? "" : value);
        }
    }

    private void putSystemVariable(Map<String, String> envVars, String key, String value) {
        if (!isBlank(value)) {
            envVars.put(key, value);
        }
    }

    /**
     * 部署参数中的 ${env.KEY} 在 master 侧解析为部署注入的环境变量
     */
    private void resolveDeployParamsPlaceholder(ServiceConfig serviceConfig, Map<String, String> envVars) {
        if (Objects.isNull(serviceConfig) || Objects.isNull(serviceConfig.getEnvParams())
                || envVars.isEmpty()) {
            return;
        }
        for (ServiceConfig.ContainerEnv containerEnv : serviceConfig.getEnvParams()) {
            if (Objects.isNull(containerEnv) || containerEnv.isRelated()
                    || isBlank(containerEnv.getValue())) {
                continue;
            }
            containerEnv.setValue(replacePlaceholder(containerEnv.getValue(), envVars));
        }
    }

    private String replacePlaceholder(String text, Map<String, String> envVars) {
        Matcher matcher = ENV_PLACEHOLDER_PATTERN.matcher(text);
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            String key = matcher.group(1);
            String replacement = envVars.containsKey(key)
                    ? (envVars.get(key) == null ? "" : envVars.get(key)) : matcher.group(0);
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(buffer);
        return buffer.toString();
    }

    private void wrapBuildContext(SubDispatchLogBO subDispatchLogBO, DeployContext deployContext) {
        DispatchLogBO dispatchLog = dispatchLogRepository.getDispatchLog(
                subDispatchLogBO.getLogId());
        String nodeId = subDispatchLogBO.getExecuteId();
        String pipelineHistoryId = dispatchLog.getSourceRecordId();
        NodeRecordBO nodeRecord = nodeRecordRepository.getRecordsByNodeIdAndHistory(pipelineHistoryId,
                nodeId);
        Map<String, Object> context = nodeRecord.getPipelineContext();
        if (Objects.nonNull(context)) {
            deployContext.setImageName(String.valueOf(context.get(WindyConstants.IMAGE_NAME)));
            deployContext.setBuildFilePath(String.valueOf(context.get(WindyConstants.BUILD_FILE_PATH)));
        }
    }

    private void wrapArtifactContext(TaskNode taskNode, DeployContext deployContext) {
        String historyId = taskNode.getHistoryId();
        if (isBlank(historyId) && !isBlank(taskNode.getLogId())) {
            DispatchLogBO dispatchLog = dispatchLogRepository.getDispatchLog(taskNode.getLogId());
            historyId = Objects.nonNull(dispatchLog) ? dispatchLog.getSourceRecordId() : null;
        }
        if (isBlank(historyId)) {
            return;
        }
        PipelineHistoryBO history = pipelineHistoryRepository.getPipelineHistory(historyId);
        if (Objects.isNull(history) || isBlank(history.getArtifactId())) {
            return;
        }
        PipelineArtifactBO artifact = artifactRepository.getArtifact(history.getArtifactId());
        if (Objects.isNull(artifact)) {
            log.warn("deploy artifact not found historyId={} artifactId={}", historyId,
                    history.getArtifactId());
            return;
        }
        deployContext.setArtifactId(artifact.getArtifactId());
        deployContext.setArtifactVersion(
                defaultIfBlank(artifact.getVersion(), history.getArtifactVersion()));
        deployContext.setArtifactType(
                defaultIfBlank(artifact.getType(), history.getArtifactType()));
        deployContext.setArtifactDigest(
                defaultIfBlank(artifact.getDigest(), history.getArtifactDigest()));
        deployContext.setArtifactRepoUrl(artifact.getRepoUrl());
        deployContext.setArtifactFilePath(artifact.getFilePath());
        deployContext.setArtifactFileName(resolveArtifactFileName(artifact));
        GenerateMavenConfigDto mavenConfig = systemConfigRepository.getMavenConfig();
        if (Objects.nonNull(mavenConfig)) {
            deployContext.setMavenUrl(mavenConfig.getMavenUrl());
            deployContext.setMavenUser(mavenConfig.getUserName());
            deployContext.setMavenPassword(mavenConfig.getPassword());
        }
    }

    private String resolveArtifactFileName(PipelineArtifactBO artifact) {
        String pathValue = defaultIfBlank(artifact.getFilePath(), artifact.getRepoUrl());
        if (!isBlank(pathValue)) {
            int queryIndex = pathValue.indexOf('?');
            String cleanPath = queryIndex >= 0 ? pathValue.substring(0, queryIndex) : pathValue;
            int index = cleanPath.lastIndexOf('/');
            String name = index >= 0 ? cleanPath.substring(index + 1) : cleanPath;
            if (!isBlank(name)) {
                return name;
            }
        }
        return artifact.getArtifactId() + "-" + artifact.getVersion() + ".jar";
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String defaultIfBlank(String value, String defaultValue) {
        return isBlank(value) ? defaultValue : value;
    }
}
