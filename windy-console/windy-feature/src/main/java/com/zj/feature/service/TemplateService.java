package com.zj.feature.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.zj.contract.support.json.ContractJson;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.model.rpc.PageSize;
import com.zj.feature.entity.ExecuteTemplateDto;
import com.zj.contract.model.feature.ExecutorUnit;
import com.zj.common.enums.InvokerType;
import com.zj.common.enums.TemplateType;
import com.zj.contract.event.PluginChangedEvent;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.feature.ExecutePointBO;
import com.zj.domain.entity.bo.feature.ExecuteTemplateBO;
import com.zj.domain.entity.bo.feature.PluginInfoBO;
import com.zj.domain.entity.bo.service.ResourceMemberBO;
import com.zj.domain.entity.enums.MemberType;
import com.zj.domain.entity.enums.SourceStatus;
import com.zj.domain.repository.demand.IMemberCommandRepository;
import com.zj.domain.repository.feature.IExecutePointCommandRepository;
import com.zj.domain.repository.feature.IExecuteTemplateCommandRepository;
import com.zj.domain.repository.feature.IPluginCommandRepository;
import com.zj.feature.entity.BatchTemplates;
import com.zj.feature.entity.RelatedTemplateDto;
import com.zj.feature.entity.UploadResultDto;
import com.zj.plugin.loader.Feature;
import com.zj.plugin.loader.FeatureDefine;
import com.zj.plugin.loader.ParameterDefine;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.stream.Collectors;

@Slf4j
@Service
public class TemplateService {

    public static final String PLUGINS_PATH = "plugins";
    private final UniqueIdService uniqueIdService;
    private final IExecuteTemplateCommandRepository templateRepository;
    private final IExecutePointCommandRepository executePointRepository;
    private final IPluginCommandRepository pluginRepository;
    private final IMemberCommandRepository memberRepository;
    private final ApplicationEventPublisher eventPublisher;

    public TemplateService(UniqueIdService uniqueIdService,
                           IExecuteTemplateCommandRepository templateRepository,
                           IExecutePointCommandRepository executePointRepository, IPluginCommandRepository pluginRepository,
                           IMemberCommandRepository memberRepository, ApplicationEventPublisher eventPublisher) {
        this.uniqueIdService = uniqueIdService;
        this.templateRepository = templateRepository;
        this.executePointRepository = executePointRepository;
        this.pluginRepository = pluginRepository;
        this.memberRepository = memberRepository;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 插件集合发生变化时发布事件，由监听方在事务提交后通知 master 扇出刷新。
     * 发布本身不影响插件的主流程，通知失败由 client 的定时轮询兜底
     * */
    private void publishPluginChanged(String reason) {
        PluginChangedEvent event = new PluginChangedEvent();
        event.setReason(reason);
        eventPublisher.publishEvent(event);
    }

    public PageSize<ExecuteTemplateDto> getTemplatePage(String serviceId, Integer pageNo, Integer size, String name) {
        PageSize<ExecuteTemplateBO> templateIPage = templateRepository.getPage(serviceId, pageNo, size, name);
        PageSize<ExecuteTemplateDto> pageSize = new PageSize<>();
        if (CollectionUtils.isEmpty(templateIPage.getData())) {
            pageSize.setTotal(0);
            return pageSize;
        }

        List<ExecuteTemplateDto> templateDTOS = templateIPage.getData().stream()
                .map(this::toExecuteTemplateDto).collect(Collectors.toList());
        pageSize.setData(templateDTOS);
        pageSize.setTotal(templateIPage.getTotal());
        return pageSize;
    }

    public List<ExecuteTemplateDto> getAllTemplates() {
        List<ExecuteTemplateBO> executeTemplates = templateRepository.getAllTemplates();
        return executeTemplates.stream().map(this::toExecuteTemplateDto).collect(Collectors.toList());
    }

    public ExecuteTemplateDto getExecuteTemplate(String templateId) {
        ExecuteTemplateBO executeTemplate = templateRepository.getExecuteTemplate(templateId);
        return toExecuteTemplateDto(executeTemplate);
    }

    public String createTemplate(ExecuteTemplateDto executeTemplateDto) {
        ExecuteTemplateBO executeTemplate = buildExecuteTemplateDto(executeTemplateDto);
        boolean result = templateRepository.save(executeTemplate);
        return result ? executeTemplate.getTemplateId() : "";
    }

    public String updateTemplate(ExecuteTemplateDto executeTemplateDto) {
        ExecuteTemplateBO executeTemplate = OrikaUtil.convert(executeTemplateDto,
                ExecuteTemplateBO.class);
        executeTemplate.setUpdateTime(System.currentTimeMillis());
        executeTemplate.setParameterDefines(executeTemplateDto.getParams());
        executeTemplate.setHeaders(executeTemplateDto.getHeaders());
        return templateRepository.updateTemplate(executeTemplate)
                ? executeTemplate.getTemplateId() : "";
    }

    public Boolean deleteExecuteTemplate(String templateId) {
        ExecuteTemplateDto executeTemplate = getExecuteTemplate(templateId);
        if (Objects.isNull(executeTemplate)) {
            log.info("can not find template={}", templateId);
            throw new ApiException(ErrorCode.TEMPLATE_NOT_FIND);
        }

        String pluginId = executeTemplate.getSource();
        if (StringUtils.isNotBlank(pluginId)) {
            // 如果插件关联的所有模版都被删除，那么默认删除插件
            List<ExecuteTemplateBO> pluginTemplates = templateRepository.getPluginTemplates(pluginId);
            boolean existOtherTemplates = pluginTemplates.stream().anyMatch(template -> !Objects.equals(templateId,
                    template.getTemplateId()));
            if (!existOtherTemplates) {
                boolean deletePlugin = pluginRepository.deletePlugin(pluginId);
                log.info("there is not plugin's template , delete plugin={} result={}", pluginId, deletePlugin);
            }
        }
        return templateRepository.deleteTemplate(templateId);
    }


    @Transactional
    public Boolean refreshTemplate(String templateId) {
        List<ExecutePointBO> executePoints = executePointRepository.getTemplateExecutePoints(templateId);
        if (CollectionUtils.isEmpty(executePoints)) {
            return true;
        }

        ExecuteTemplateBO executeTemplate = templateRepository.getExecuteTemplate(templateId);
        List<ExecutePointBO> updatePoints = executePoints.stream().peek(executePoint -> {
            ExecutorUnit executorUnit = exchangeTemplate(executePoint, executeTemplate);
            executePoint.setExecutorUnit(executorUnit);
        }).collect(Collectors.toList());

        return executePointRepository.updateBatch(updatePoints);
    }

    private ExecutorUnit exchangeTemplate(ExecutePointBO executePoint, ExecuteTemplateBO executeTemplate) {
        ExecutorUnit executorUnit = executePoint.getExecutorUnit();
        executorUnit.setService(executeTemplate.getService());
        executorUnit.setMethod(executeTemplate.getMethod());
        executorUnit.setInvokeType(executeTemplate.getInvokeType());
        Map<String, String> map = executeTemplate.getHeaders();
        executorUnit.setHeaders(map);
        Map<String, ParameterDefine> pointParameterMap = executorUnit.getParams().stream().collect(
                Collectors.toMap(ParameterDefine::getParamKey, param -> param));

        //存量执行点的执行菜单使用最新模版的配置，只需替换value即可
        List<ParameterDefine> parameterDefines = executeTemplate.getParameterDefines();
        parameterDefines.forEach(param -> {
            ParameterDefine parameterDefine = pointParameterMap.get(param.getParamKey());
            if (Objects.nonNull(parameterDefine)) {
                param.setValue(parameterDefine.getValue());
            }
        });
        executorUnit.setParams(parameterDefines);
        executorUnit.setRelatedId(executeTemplate.getRelatedId());
        return executorUnit;
    }

    @Transactional
    public UploadResultDto uploadTemplate(MultipartFile file, String serviceId) {
        try {
            List<FeatureDefine> featureDefines = parseJarFile(file);
            if (CollectionUtils.isEmpty(featureDefines)) {
                log.info("there is no templates in plugin serviceId={}", serviceId);
                throw new ApiException(ErrorCode.NO_TEMPLATE_IN_PLUGIN);
            }

            //将文件存储到数据库
            PluginInfoBO pluginInfoBO= convertPluginInfo(file, uniqueIdService.getUniqueId());
            boolean addPlugin = pluginRepository.addPlugin(pluginInfoBO);
            log.info("add plugin result={}", addPlugin);

            UploadResultDto uploadResult = new UploadResultDto();
            uploadResult.setPluginId(pluginInfoBO.getPluginId());

            List<ExecuteTemplateBO> pluginTemplates =
                    templateRepository.getTemplatesByType(Collections.singletonList(TemplateType.PLUGIN.getType()));
            //这个地方是根据上传插件解析后的模版service(全路径:包名+类名)比较关联到已存在的插件
            List<ExecuteTemplateBO> existTemplate = featureDefines.stream().map(featureDefine -> pluginTemplates.stream().filter(pluginTemplate ->
                            Objects.equals(pluginTemplate.getService(), featureDefine.getSource()))
                    .findFirst().orElse(null)).collect(Collectors.toList());
            List<String> existPlugin =   existTemplate.stream().filter(Objects::nonNull).map(ExecuteTemplateBO::getSource)
                    .filter(StringUtils::isNoneBlank).distinct().collect(Collectors.toList());
            uploadResult.setExistPlugins(existPlugin);

            List<ExecuteTemplateDto> templates = featureDefines.stream()
                    .map(featureDefine -> buildExecuteTemplateVo(featureDefine, serviceId, pluginTemplates,
                            pluginInfoBO.getPluginId())).collect(Collectors.toList());
            uploadResult.setTemplateDefines(templates);
            return uploadResult;
        } catch (Exception e) {
            log.error("save file error", e);
            throw new ApiException(ErrorCode.PARSE_PLUGIN_ERROR);
        }
    }

    private static PluginInfoBO convertPluginInfo(MultipartFile file, String pluginId) throws IOException {
        PluginInfoBO pluginInfoBO = new PluginInfoBO();
        pluginInfoBO.setPluginName(file.getOriginalFilename());
        pluginInfoBO.setStatus(SourceStatus.UNAVAILABLE.getType());
        pluginInfoBO.setPluginId(pluginId);
        pluginInfoBO.setFileData(file.getBytes());
        String hashValue = DigestUtils.md5Hex(file.getBytes());
        pluginInfoBO.setHashValue(hashValue);
        return pluginInfoBO;
    }

    private ExecuteTemplateDto buildExecuteTemplateVo(FeatureDefine define, String serviceId,
                                                      List<ExecuteTemplateBO> pluginTemplates, String pluginId) {
        ExecuteTemplateDto executeTemplateDto = new ExecuteTemplateDto();
        executeTemplateDto.setTemplateType(TemplateType.PLUGIN.getType());
        executeTemplateDto.setInvokeType(InvokerType.METHOD.getType());
        executeTemplateDto.setName(define.getName());
        executeTemplateDto.setMethod(define.getMethod());
        executeTemplateDto.setService(define.getSource());
        executeTemplateDto.setDescription(define.getDescription());
        executeTemplateDto.setParams(define.getParams());
        executeTemplateDto.setOwner(serviceId);
        executeTemplateDto.setSource(pluginId);
        pluginTemplates.stream().filter(pluginTemplate -> isSameTemplate(define, pluginTemplate)).findFirst()
                .ifPresent(pluginTemplate -> executeTemplateDto.setTemplateId(pluginTemplate.getTemplateId()));
        return executeTemplateDto;
    }

    private boolean isSameTemplate(FeatureDefine define, ExecuteTemplateBO pluginTemplate) {
        return Objects.equals(define.getSource(), pluginTemplate.getService()) && Objects.equals(define.getMethod(),
                pluginTemplate.getMethod());
    }

    private List<FeatureDefine> parseJarFile(MultipartFile file) throws IOException {
        String currentPath =
                new File("").getCanonicalPath() + File.separator + PLUGINS_PATH + File.separator;
        String filePath = currentPath + file.getOriginalFilename();
        createIfNotExist(filePath);
        FileUtils.writeByteArrayToFile(new File(filePath), file.getBytes());
        List<Feature> features = loadPlugins(filePath);
        FileUtils.delete(new File(filePath));
        return features.stream().map(Feature::scanFeatureDefines).flatMap(Collection::stream)
                .collect(Collectors.toList());
    }

    private void createIfNotExist(String filePath) {
        File fileDir = new File(filePath);
        try {
            if (!fileDir.exists()) {
                FileUtils.createParentDirectories(fileDir);
            }
        } catch (IOException e) {
            log.info("create jar dir error", e);
        }
    }

    public List<Feature> loadPlugins(String path) {
        List<Feature> features = new ArrayList<>();
        try {
            PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
            Resource[] resources = resolver.getResources("file:" + path);
            URL[] urls = new URL[resources.length];
            for (int i = 0; i < resources.length; i++) {
                urls[i] = resources[i].getURL();
            }

            URLClassLoader urlClassLoader = new URLClassLoader(urls,
                    Thread.currentThread().getContextClassLoader());
            ServiceLoader<Feature> serviceLoader = ServiceLoader.load(Feature.class, urlClassLoader);
            for (Feature feature : serviceLoader) {
                features.add(feature);
            }
            return features;
        } catch (Exception e) {
            log.error("load class error", e);
        }
        return features;
    }

    @Transactional
    public Boolean batchCreateTemplates(BatchTemplates batchTemplates) {
        if (StringUtils.isNotBlank(batchTemplates.getPluginId())) {
            String pluginId = batchTemplates.getPluginId();
            boolean enablePluginStatus = pluginRepository.enablePluginStatus(pluginId);
            log.info("enable plugin status result={}", enablePluginStatus);
        }

        //获取已存在的模版
        List<String> templateIds = batchTemplates.getTemplates().stream().map(ExecuteTemplateDto::getTemplateId)
                .collect(Collectors.toList());
        List<String> existTemplates = templateRepository.getTemplateByIds(templateIds).stream()
                .map(ExecuteTemplateBO::getTemplateId).collect(Collectors.toList());

        //更新已存在的模版
        List<ExecuteTemplateBO> templates = batchTemplates.getTemplates().stream().map(this::buildExecuteTemplateDto)
                .collect(Collectors.toList());
        templates.stream().filter(template -> existTemplates.contains(template.getTemplateId()))
                .forEach(templateRepository::updateTemplate);

        //添加新的模版
        boolean handleResult = true;
        List<ExecuteTemplateBO> createList = templates.stream()
                .filter(template -> !existTemplates.contains(template.getTemplateId())).collect(Collectors.toList());
        if (CollectionUtils.isNotEmpty(createList)) {
            handleResult = templateRepository.batchAddTemplates(createList);
        }

        if (CollectionUtils.isNotEmpty(batchTemplates.getExistPlugins())){
            boolean deletePlugin = pluginRepository.deletePlugin(batchTemplates.getExistPlugins().get(0));
            log.info("delete old plugin result={}", deletePlugin);
        }

        //启用新插件与删除旧插件都改变了可用插件集合，合并成一次刷新
        if (StringUtils.isNotBlank(batchTemplates.getPluginId())
                || CollectionUtils.isNotEmpty(batchTemplates.getExistPlugins())) {
            publishPluginChanged("enable");
        }
        return handleResult;
    }

    private ExecuteTemplateBO buildExecuteTemplateDto(ExecuteTemplateDto executeTemplateDto) {
        ExecuteTemplateBO executeTemplate = OrikaUtil.convert(executeTemplateDto,
                ExecuteTemplateBO.class);
        String templateId =
                Optional.ofNullable(executeTemplateDto.getTemplateId()).orElseGet(uniqueIdService::getUniqueId);
        executeTemplate.setTemplateId(templateId);
        executeTemplate.setCreateTime(System.currentTimeMillis());
        executeTemplate.setUpdateTime(System.currentTimeMillis());
        executeTemplate.setHeaders(executeTemplateDto.getHeaders());
        executeTemplate.setParameterDefines(executeTemplateDto.getParams());
        return executeTemplate;
    }

    public Boolean deletePlugin(String pluginId) {
        boolean result = pluginRepository.deletePlugin(pluginId);
        if (result) {
            publishPluginChanged("delete");
        }
        return result;
    }

    public List<ExecuteTemplateDto> getTemplatesByInvokeType(Integer invokeType) {
        List<ExecuteTemplateBO> templateList =
                templateRepository.getTemplatesByType(Collections.singletonList(invokeType));
        return templateList.stream().map(this::toExecuteTemplateDto).collect(Collectors.toList());
    }

    public ExecuteTemplateDto toExecuteTemplateDto(ExecuteTemplateBO executeTemplate) {
        ExecuteTemplateDto templateVo = OrikaUtil.convert(executeTemplate, ExecuteTemplateDto.class);
        templateVo.setParams(executeTemplate.getParameterDefines());
        templateVo.setHeaders(executeTemplate.getHeaders());
        return templateVo;
    }

    public List<ExecuteTemplateDto> serviceRelatedTemplates(String serviceId) {
        List<ExecuteTemplateBO> defaultTemplates = templateRepository.getToolTemplates();
        List<ResourceMemberBO> relationMembers = memberRepository.getResourceRelations(serviceId,
                MemberType.FEATURE_MEMBER.getType());
        List<String> serviceIds =
                relationMembers.stream().map(ResourceMemberBO::getRelationId).collect(Collectors.toList());
        serviceIds.add(serviceId);
        List<ExecuteTemplateBO> executeTemplates = templateRepository.getTemplatesByServiceIds(serviceIds);
        executeTemplates.addAll(defaultTemplates);
        return new ArrayList<>(executeTemplates.stream().map(this::toExecuteTemplateDto)
                //根据相同的templateId去重
                .collect(Collectors.toMap(ExecuteTemplateDto::getTemplateId, p -> p, (existing, replacement) -> existing))
                .values());
    }

    @Transactional
    public Boolean addRelatedTemplate(RelatedTemplateDto relatedTemplateDto) {
        List<ResourceMemberBO> resourceMembers =
                relatedTemplateDto.getRelatedServiceIds().stream().map(relatedServiceId -> {
                    ResourceMemberBO resourceMemberBO = new ResourceMemberBO();
                    resourceMemberBO.setResourceId(relatedTemplateDto.getServiceId());
                    resourceMemberBO.setRelationId(relatedServiceId);
                    resourceMemberBO.setMemberType(MemberType.FEATURE_MEMBER.getType());
                    return resourceMemberBO;
                }).collect(Collectors.toList());
        return memberRepository.batchUpdateMembers(resourceMembers, MemberType.FEATURE_MEMBER.getType());
    }


}
