package com.zj.client.handler.generate;

import com.zj.client.config.GlobalEnvConfig;
import com.zj.client.entity.bo.ApiItem;
import com.zj.client.entity.bo.ApiItem.MethodParam;
import com.zj.client.entity.bo.EntityItem.PropertyItem;
import com.zj.client.entity.bo.FreemarkerContext;
import com.zj.client.handler.notify.ITaskExecutionNotify;
import com.zj.client.handler.pipeline.build.maven.MavenExecutableResolver;
import com.zj.client.service.BuildProcessRegistry;
import com.zj.client.service.BuildSlotPool;
import com.zj.client.utils.FreemarkerUtils;
import com.zj.client.utils.ProcessExecutor;
import com.zj.common.enums.Position;
import com.zj.common.id.UniqueIdService;
import com.zj.common.utils.IpUtils;
import com.zj.common.utils.OrikaUtil;
import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.contract.event.payload.GenerateRecordPayload;
import com.zj.contract.model.feature.exec.GenerateParam;
import com.zj.contract.model.generate.GenerateDetail;
import com.zj.contract.model.service.ApiModel;
import com.zj.contract.model.service.ApiParamModel;
import com.zj.contract.support.enums.NotifyType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.plugin.loader.ParamValueType;
import freemarker.template.Template;
import freemarker.template.TemplateException;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.maven.model.Build;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.DeploymentRepository;
import org.apache.maven.model.DistributionManagement;
import org.apache.maven.model.Model;
import org.apache.maven.model.Parent;
import org.apache.maven.model.Plugin;
import org.apache.maven.model.PluginExecution;
import org.apache.maven.model.io.xpp3.MavenXpp3Writer;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.lang.model.SourceVersion;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@Slf4j
@Component
public class MavenGenerator {

  public static final String ROOT_MAIN_PATH =
      File.separator + "src" + File.separator + "main" + File.separator + "java" + File.separator;
  public static final String POM_XML_FILE = "pom.xml";
  public static final String SETTING_XML = "setting.xml";
  public static final int SUCCESS_CODE = 0;

  /**
   * 进度通知的最小间隔：deploy 输出行数很多，逐行通知会把队列与 master 写放大
   */
  private static final long PROGRESS_NOTIFY_INTERVAL_MILLIS = 1000L;

  /**
   * 单条记录保留的最大日志行数，避免全量累积的载荷无限膨胀
   */
  private static final int MAX_MESSAGE_COUNT = 200;

  private static final int OUTPUT_TAIL_LIMIT = 50;

  private static final Set<String> HTTP_METHODS = new HashSet<>(Arrays.asList(
      "GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS"));

  /**
   * 不需要生成 model 类的原生类型，缺 List/Object/BigDecimal/Date 等会生成同名的错误实体类
   */
  private static final Set<String> NATIVE_TYPES = new HashSet<>(Arrays.asList(
      "String", "Integer", "Long", "Short", "Byte", "Boolean", "Float", "Double", "Character",
      "BigDecimal", "BigInteger", "Date", "LocalDate", "LocalDateTime", "List", "Set", "Map",
      "Collection", "Object", "Void"));

  private Template entityFtl;
  private Template serviceFtl;
  private Template restFtl;
  private final String SERVICE_FILE_PATH =
      File.separator + "service" + File.separator + "I%sService.java";
  private final String ENTITY_FILE_PATH = File.separator + "model" + File.separator + "%s.java";
  private final String REST_FILE_PATH = File.separator + "rest" + File.separator + "%sRest.java";
  private final Map<String, GenerateState> recordMap = new ConcurrentHashMap<>();
  private final GlobalEnvConfig globalEnvConfig;
  private final UniqueIdService uniqueIdService;
  private final ITaskExecutionNotify resultEventNotify;
  private final Executor generatePool;
  private final BuildSlotPool buildSlotPool;
  private final BuildProcessRegistry buildProcessRegistry;

  public MavenGenerator(GlobalEnvConfig globalEnvConfig, UniqueIdService uniqueIdService,
      ITaskExecutionNotify resultEventNotify, @Qualifier("generatePool") Executor generatePool,
      BuildSlotPool buildSlotPool, BuildProcessRegistry buildProcessRegistry) {
    this.globalEnvConfig = globalEnvConfig;
    this.uniqueIdService = uniqueIdService;
    this.resultEventNotify = resultEventNotify;
    this.generatePool = generatePool;
    this.buildSlotPool = buildSlotPool;
    this.buildProcessRegistry = buildProcessRegistry;
    try {
      entityFtl = FreemarkerUtils.getInstance().getTemplate("Entity.ftl");
      serviceFtl = FreemarkerUtils.getInstance().getTemplate("Service.ftl");
      restFtl = FreemarkerUtils.getInstance().getTemplate("Controller.ftl");
    } catch (Exception e) {
      log.error("load ftl template file error", e);
    }
  }

  public boolean startGenerate(GenerateParam generateDto) {
    String recordId = uniqueIdService.getUniqueId();
    saveGenerateRecord(generateDto, recordId);
    try {
      CompletableFuture.runAsync(() -> runGenerate(generateDto, recordId), generatePool);
      return true;
    } catch (RuntimeException e) {
      //池满被拒绝时不能让记录停在 RUNNING：CREATE 已经发出，这里补一条失败终态
      log.error("submit generate task error recordId={}", recordId, e);
      updateMessage(recordId, ProcessStatus.FAIL, "submit generate task rejected");
      recordMap.remove(recordId);
      return false;
    }
  }

  private void saveGenerateRecord(GenerateParam generateDto, String recordId) {
    String clientIp = IpUtils.getLocalIP();
    recordMap.put(recordId,
        new GenerateState(generateDto.getMasterIp(), clientIp, generateDto.getLogId()));

    GenerateRecordPayload generateRecordBO = new GenerateRecordPayload();
    generateRecordBO.setServiceId(generateDto.getServiceId());
    generateRecordBO.setRecordId(recordId);
    generateRecordBO.setVersion(generateDto.getVersion());
    generateRecordBO.setCreateTime(System.currentTimeMillis());
    generateRecordBO.setUpdateTime(System.currentTimeMillis());
    generateRecordBO.setGenerateResult(Collections.singletonList("start generate maven version"));
    generateRecordBO.setStatus(ProcessStatus.RUNNING.getType());
    generateRecordBO.setDescription(generateDto.getDescription());
    GenerateDetail params = OrikaUtil.convert(generateDto, GenerateDetail.class);
    generateRecordBO.setGenerateParams(params);

    TaskExecutionNotifyEvent resultEvent = new TaskExecutionNotifyEvent().executeId(recordId)
        .notifyType(NotifyType.CREATE_GENERATE_MAVEN).status(ProcessStatus.RUNNING)
        .masterIP(generateDto.getMasterIp()).clientIp(clientIp).logId(generateDto.getLogId())
        .params(generateRecordBO);
    resultEventNotify.submit(resultEvent);
  }

  public void runGenerate(GenerateParam generateDto, String recordId) {
    String projectPath = null;
    String settingPath = null;
    try {
      //0 校验生成参数，非法类名/类型/方法提前失败，避免生成无法编译的代码
      validateGenerateParam(generateDto);

      //1 创建项目目录，按服务与记录隔离，避免同服务并发生成互相覆盖
      log.info("step1 create project dir");
      projectPath = globalEnvConfig.getGenerateWorkspace(generateDto.getService(), recordId);
      if (!createProjectDir(projectPath)) {
        updateMessage(recordId, ProcessStatus.FAIL, "init project dir error");
        return;
      }

      //2 创建pom文件
      log.info("step2 create project pom.xml");
      String pomPath = projectPath + File.separator + POM_XML_FILE;
      if (!createPomFile(pomPath, generateDto)) {
        updateMessage(recordId, ProcessStatus.FAIL, "create project pom file error");
        return;
      }

      //3 创建项目代码
      log.info("step3 create project code");
      try {
        createProjectCode(generateDto, projectPath);
      } catch (Exception e) {
        log.error("create project code error", e);
        updateMessage(recordId, ProcessStatus.FAIL,
            "create project java files error: " + StringUtils.defaultString(e.getMessage()));
        return;
      }

      //4 创建setting文件
      log.info("step4 create project setting.xml");
      settingPath = projectPath + File.separator + SETTING_XML;
      if (!createSettingFile(settingPath, generateDto.getMavenUser(), generateDto.getMavenPwd())) {
        updateMessage(recordId, ProcessStatus.FAIL, "create maven setting file error");
        return;
      }

      //5 部署到远程仓库
      log.info("step5 start deploy remote repository");
      String mavenPath = Optional.ofNullable(generateDto.getBuildPath())
          .filter(StringUtils::isNotBlank).orElseGet(globalEnvConfig::getMavenPath);
      ProcessExecutor.Result deployResult = deployRepository(projectPath, settingPath, mavenPath,
          generateDto.getMavenRepository(), recordId, line -> updateMessage(recordId, line));
      ProcessStatus status = deployResult.isSuccess() ? ProcessStatus.SUCCESS
          : deployResult.isTimedOut() ? ProcessStatus.TIMEOUT : ProcessStatus.FAIL;
      String resultMessage = "generate maven code result " + status.name();
      if (!deployResult.isSuccess()) {
        resultMessage = resultMessage + ", exitCode=" + deployResult.getExitCode()
            + (deployResult.isTimedOut() ? ", deploy timeout" : "");
      }
      updateMessage(recordId, status, resultMessage);
      log.info("deploy maven jar result status={} exitCode={}", status, deployResult.getExitCode());
    } catch (Exception e) {
      log.error("generate error recordId={}", recordId, e);
      updateMessage(recordId, ProcessStatus.FAIL,
          "generate maven code error: " + StringUtils.defaultString(e.getMessage()));
    } finally {
      //setting.xml 含明文仓库密码，部署结束必须删除；项目目录按 recordId 隔离，一并清理避免磁盘堆积
      deleteQuietly(settingPath);
      deleteQuietly(projectPath);
      recordMap.remove(recordId);
    }
  }

  public void updateMessage(String recordId, String message) {
    updateMessage(recordId, ProcessStatus.RUNNING, message);
  }

  public void updateMessage(String recordId, ProcessStatus status, String message) {
    GenerateState state = recordMap.computeIfAbsent(recordId,
        key -> new GenerateState(null, IpUtils.getLocalIP(), null));
    if (!state.append(message, status)) {
      return;
    }
    GenerateRecordPayload generateParam = new GenerateRecordPayload();
    generateParam.setRecordId(recordId);
    generateParam.setGenerateResult(state.snapshot());
    TaskExecutionNotifyEvent resultEvent = new TaskExecutionNotifyEvent().executeId(recordId)
        .notifyType(NotifyType.UPDATE_GENERATE_MAVEN).status(status)
        .masterIP(state.getMasterIp()).clientIp(state.getClientIp()).logId(state.getLogId())
        .params(generateParam);
    resultEventNotify.submit(resultEvent);
  }

  private ProcessExecutor.Result deployRepository(String projectPath, String settingPath,
      String mavenPath, String repository, String recordId, Consumer<String> outputConsumer) {
    String executable = MavenExecutableResolver.resolve(globalEnvConfig, mavenPath);
    Integer slot = null;
    BuildProcessRegistry.BuildProcess processToken = null;
    try {
      slot = buildSlotPool.acquire();
      List<String> command = new ArrayList<>();
      command.add(executable);
      command.add("-B");
      command.add("-ntp");
      command.add("-U");
      command.add("clean");
      command.add("deploy");
      command.add("-Dmaven.test.skip=true");
      command.add("-Dmaven.install.skip=true");
      //参数以列表传递，不再拼成带空格的单行，路径含空格也不会被拆坏
      command.add("-s");
      command.add(new File(settingPath).getAbsolutePath());
      command.add("-DaltDeploymentRepository=maven_remote::default::" + repository);
      command.add("-Dmaven.repo.local=" + globalEnvConfig.getMavenRepositorySlot(slot));

      processToken = buildProcessRegistry.register(recordId, recordId);
      ProcessExecutor.Result result = ProcessExecutor.execute(command, new File(projectPath), null,
          globalEnvConfig.getGenerateDeployTimeoutMillis(), outputConsumer, processToken,
          OUTPUT_TAIL_LIMIT);
      if (result.isTimedOut()) {
        outputConsumer.accept("maven deploy timeout, process killed");
      }
      return result;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("generate task interrupted while waiting build slot");
    } finally {
      if (Objects.nonNull(processToken)) {
        buildProcessRegistry.unregister(recordId, processToken);
      }
      buildSlotPool.release(slot);
    }
  }

  private boolean createSettingFile(String settingPath, String userName, String password) {
    try {
      Document doc = buildSettingsFileDocument(userName, password);
      writeDocumentToFile(doc, settingPath);
      return true;
    } catch (Exception e) {
      log.error("create settings file error", e);
    }
    return false;
  }

  private static Document buildSettingsFileDocument(String userName, String password)
      throws ParserConfigurationException {
    DocumentBuilderFactory docFactory = DocumentBuilderFactory.newInstance();
    DocumentBuilder docBuilder = docFactory.newDocumentBuilder();
    Document doc = docBuilder.newDocument();
    Element settings = doc.createElement("settings");
    doc.appendChild(settings);
    Element servers = doc.createElement("servers");
    settings.appendChild(servers);
    Element server = doc.createElement("server");
    servers.appendChild(server);
    Element id = doc.createElement("id");
    id.appendChild(doc.createTextNode("maven_remote"));
    server.appendChild(id);
    Element user = doc.createElement("username");
    user.appendChild(doc.createTextNode(userName));
    server.appendChild(user);
    Element pwd = doc.createElement("password");
    pwd.appendChild(doc.createTextNode(password));
    server.appendChild(pwd);
    return doc;
  }

  private void writeDocumentToFile(Document doc, String filePath) throws TransformerException {
    TransformerFactory transformerFactory = TransformerFactory.newInstance();
    Transformer transformer = transformerFactory.newTransformer();
    transformer.setOutputProperty(OutputKeys.INDENT, "yes");

    DOMSource source = new DOMSource(doc);
    StreamResult result = new StreamResult(new File(filePath));
    transformer.transform(source, result);
  }

  private void validateGenerateParam(GenerateParam generateDto) {
    validatePackageName(generateDto.getPackageName());
    List<ApiModel> apiList = Optional.ofNullable(generateDto.getApiList())
        .orElse(Collections.emptyList());
    if (apiList.isEmpty()) {
      throw new IllegalArgumentException("api list is empty");
    }
    apiList.forEach(this::validateApiModel);
  }

  private void validateApiModel(ApiModel apiModel) {
    if (Objects.isNull(apiModel)) {
      throw new IllegalArgumentException("api model is null");
    }
    String apiName = StringUtils.defaultIfBlank(apiModel.getApiName(), apiModel.getClassName());
    validateIdentifier("接口[" + apiName + "]类名", apiModel.getClassName());
    validateIdentifier("接口[" + apiName + "]方法名", apiModel.getClassMethod());
    validateIdentifier("接口[" + apiName + "]响应类名", apiModel.getResultClass());
    if (StringUtils.isNotBlank(apiModel.getBodyClass())) {
      validateIdentifier("接口[" + apiName + "]请求体类名", apiModel.getBodyClass());
    }
    normalizeHttpMethod(apiModel.getMethod());

    Optional.ofNullable(apiModel.getRequestParamList()).orElse(Collections.emptyList())
        .forEach(param -> validateRequestParam(apiModel, apiName, param, false));
    Optional.ofNullable(apiModel.getResponseParamList()).orElse(Collections.emptyList())
        .forEach(param -> validateResponseParam(apiName, param, false));
  }

  private void validateRequestParam(ApiModel apiModel, String apiName, ApiParamModel param,
      boolean nested) {
    if (Objects.isNull(param)) {
      throw new IllegalArgumentException("接口[" + apiName + "]存在空的请求参数");
    }
    String paramKey = param.getParamKey();
    String objectName = param.getObjectName();
    if (StringUtils.isBlank(paramKey)) {
      throw new IllegalArgumentException("接口[" + apiName + "]请求参数缺少名称");
    }
    validateIdentifier("接口[" + apiName + "]请求参数名", paramKey);
    if (StringUtils.isBlank(objectName)) {
      throw new IllegalArgumentException("接口[" + apiName + "]请求参数[" + paramKey + "]未配置类型");
    }
    validateIdentifier("接口[" + apiName + "]请求参数[" + paramKey + "]类型", objectName);
    if (!nested) {
      String position = param.getPosition();
      if (!isSupportedPosition(position)) {
        throw new IllegalArgumentException(
            "接口[" + apiName + "]请求参数[" + paramKey + "]的位置不合法: " + position);
      }
      if (Position.isBodyPosition(position) && StringUtils.isBlank(apiModel.getBodyClass())) {
        throw new IllegalArgumentException("接口[" + apiName + "]存在Body参数但未配置请求体类名");
      }
    }
    if (Objects.equals(param.getType(), ParamValueType.Object.name())) {
      Optional.ofNullable(param.getChildren()).orElse(Collections.emptyList())
          .forEach(child -> validateRequestParam(apiModel, apiName, child, true));
    }
  }

  private void validateResponseParam(String apiName, ApiParamModel param, boolean nested) {
    if (Objects.isNull(param)) {
      throw new IllegalArgumentException("接口[" + apiName + "]存在空的响应参数");
    }
    String paramKey = param.getParamKey();
    String objectName = param.getObjectName();
    if (StringUtils.isBlank(paramKey)) {
      throw new IllegalArgumentException("接口[" + apiName + "]响应参数缺少名称");
    }
    validateIdentifier("接口[" + apiName + "]响应参数名", paramKey);
    if (StringUtils.isBlank(objectName)) {
      throw new IllegalArgumentException("接口[" + apiName + "]响应参数[" + paramKey + "]未配置类型");
    }
    validateIdentifier("接口[" + apiName + "]响应参数[" + paramKey + "]类型", objectName);
    if (Objects.equals(param.getType(), ParamValueType.Object.name())) {
      Optional.ofNullable(param.getChildren()).orElse(Collections.emptyList())
          .forEach(child -> validateResponseParam(apiName, child, true));
    }
  }

  private static boolean isSupportedPosition(String position) {
    return Position.Path.name().equals(position) || Position.Query.name().equals(position)
        || Position.Header.name().equals(position) || Position.Body.name().equals(position);
  }

  private static void validatePackageName(String packageName) {
    if (StringUtils.isBlank(packageName)) {
      throw new IllegalArgumentException("package name is empty");
    }
    for (String segment : packageName.split("\\.", -1)) {
      validateIdentifier("包名", segment);
    }
  }

  private static void validateIdentifier(String fieldDesc, String value) {
    if (StringUtils.isBlank(value) || !SourceVersion.isIdentifier(value)
        || SourceVersion.isKeyword(value)) {
      throw new IllegalArgumentException(fieldDesc + " 不是合法的Java标识符: " + value);
    }
  }

  private static String normalizeHttpMethod(String method) {
    String normalized = StringUtils.upperCase(StringUtils.trimToEmpty(method));
    if (!HTTP_METHODS.contains(normalized)) {
      throw new IllegalArgumentException("不支持的请求方法: " + method);
    }
    return normalized;
  }

  private void createProjectCode(GenerateParam generateDto, String projectPath) throws Exception {
    List<ApiModel> apiList = Optional.ofNullable(generateDto.getApiList())
        .orElse(Collections.emptyList());
    String packageName = generateDto.getPackageName();
    //按照类名分组对应同一个类存在不同的方法
    Map<String, List<ApiModel>> apiMap = apiList.stream()
        .collect(Collectors.groupingBy(ApiModel::getClassName, LinkedHashMap::new,
            Collectors.toList()));

    //同名实体可能被多个接口/请求与响应引用，先汇总字段再统一写文件，避免重复生成或字段丢失
    Map<String, Map<String, PropertyItem>> entityProperties = new LinkedHashMap<>();
    apiMap.forEach((className, apiModels) -> apiModels.forEach(apiModel -> {
      List<ApiParamModel> bodyParams = Optional.ofNullable(apiModel.getRequestParamList())
          .orElse(Collections.emptyList()).stream()
          .filter(param -> Position.isBodyPosition(param.getPosition()))
          .collect(Collectors.toList());
      collectEntityProperties(entityProperties, bodyParams, apiModel.getBodyClass());
      collectEntityProperties(entityProperties,
          Optional.ofNullable(apiModel.getResponseParamList()).orElse(Collections.emptyList()),
          apiModel.getResultClass());
    }));

    for (Map.Entry<String, Map<String, PropertyItem>> entry : entityProperties.entrySet()) {
      writeEntityFile(projectPath, packageName, entry.getKey(), entry.getValue().values());
    }
    boolean importModel = !entityProperties.isEmpty();

    for (Map.Entry<String, List<ApiModel>> entry : apiMap.entrySet()) {
      String className = entry.getKey();
      FreemarkerContext freemarkerContext = new FreemarkerContext();
      freemarkerContext.setPackageName(packageName);
      freemarkerContext.setClassName(className);
      freemarkerContext.setParamList(convertApiItems(entry.getValue()));
      freemarkerContext.setImportModel(importModel);

      String restClassPath = createClassFilePath(projectPath, packageName, REST_FILE_PATH, className);
      writeData2File(freemarkerContext, restClassPath, restFtl);

      String serviceClassPath =
          createClassFilePath(projectPath, packageName, SERVICE_FILE_PATH, className);
      writeData2File(freemarkerContext, serviceClassPath, serviceFtl);
    }
  }

  private void collectEntityProperties(Map<String, Map<String, PropertyItem>> entityProperties,
      List<ApiParamModel> apiParamModels, String className) {
    if (StringUtils.isBlank(className) || isNativeClass(className)) {
      return;
    }
    Map<String, PropertyItem> properties =
        entityProperties.computeIfAbsent(className, key -> new LinkedHashMap<>());
    if (Objects.isNull(apiParamModels)) {
      return;
    }
    for (ApiParamModel apiParamModel : apiParamModels) {
      String fieldName = apiParamModel.getParamKey();
      String fieldType = apiParamModel.getObjectName();
      if (StringUtils.isBlank(fieldName)) {
        throw new IllegalArgumentException("类[" + className + "]存在空的字段名");
      }
      if (StringUtils.isBlank(fieldType)) {
        throw new IllegalArgumentException("类[" + className + "]字段[" + fieldName + "]未配置类型");
      }
      validateIdentifier("类[" + className + "]字段名", fieldName);
      validateIdentifier("类[" + className + "]字段类型", fieldType);
      properties.putIfAbsent(fieldName, buildPropertyItem(fieldName, fieldType));
      if (Objects.equals(apiParamModel.getType(), ParamValueType.Object.name())) {
        collectEntityProperties(entityProperties, apiParamModel.getChildren(), fieldType);
      }
    }
  }

  private void writeEntityFile(String projectPath, String packageName, String className,
      Collection<PropertyItem> properties) throws Exception {
    FreemarkerContext freemarkerContext = new FreemarkerContext();
    freemarkerContext.setPackageName(packageName);
    freemarkerContext.setClassName(className);
    freemarkerContext.setProperties(new ArrayList<>(properties));
    String entityPath = createClassFilePath(projectPath, packageName, ENTITY_FILE_PATH, className);
    writeData2File(freemarkerContext, entityPath, entityFtl);
  }

  private PropertyItem buildPropertyItem(String name, String type) {
    PropertyItem propertyItem = new PropertyItem();
    propertyItem.setName(name);
    propertyItem.setType(type);
    propertyItem.setNameUpper(capitalize(name, true));
    return propertyItem;
  }

  private boolean isNativeClass(String className) {
    return NATIVE_TYPES.contains(className);
  }

  private List<ApiItem> convertApiItems(List<ApiModel> apiModels) {
    return apiModels.stream().map(apiModel -> {
      ApiItem apiItem = new ApiItem();
      apiItem.setUri(apiModel.getResource());
      apiItem.setHttpMethod(normalizeHttpMethod(apiModel.getMethod()));
      apiItem.setResultClass(apiModel.getResultClass());
      apiItem.setMethodName(apiModel.getClassMethod());
      apiItem.setBodyClass(apiModel.getBodyClass());
      apiItem.setLowerBodyClass(capitalize(apiModel.getBodyClass(), false));

      //Body 参数由 bodyClass 整体承载，其余位置的参数才逐个渲染为方法签名
      List<MethodParam> methodParamList = Optional.ofNullable(apiModel.getRequestParamList())
          .orElse(Collections.emptyList()).stream()
          .filter(req -> !Position.isBodyPosition(req.getPosition()))
          .map(req -> {
            MethodParam methodParam = new MethodParam();
            methodParam.setName(req.getParamKey());
            methodParam.setRequired(String.valueOf(req.isRequired()));
            methodParam.setPosition(req.getPosition());
            methodParam.setType(req.getObjectName());
            return methodParam;
          }).collect(Collectors.toList());
      apiItem.setParams(methodParamList);
      return apiItem;
    }).collect(Collectors.toList());
  }

  public void writeData2File(Object data, String filePath, Template tpl)
      throws TemplateException, IOException {
    File file = new File(filePath);
    File parent = file.getParentFile();
    if (Objects.nonNull(parent) && !parent.exists() && !parent.mkdirs() && !parent.exists()) {
      throw new IOException("create target dir error, path=" + parent.getPath());
    }
    //同名实体/类重复出现时以最后一次汇总结果覆盖，占位文件不能跳过写入
    try (Writer writer = new BufferedWriter(
        new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8))) {
      tpl.process(data, writer);
    }
  }

  private static String createClassFilePath(String projectPath, String packageName,
      String fileTypePath, String className) {
    String packagePath = packageName.replace(".", "/");
    return projectPath + ROOT_MAIN_PATH + packagePath + String.format(fileTypePath, className);
  }

  public String capitalize(String input, boolean isUpper) {
    if (input == null || input.isEmpty()) {
      return input;
    }
    char str = Optional.of(isUpper).filter(upper -> upper)
        .map(upper -> Character.toUpperCase(input.charAt(0)))
        .orElse(Character.toLowerCase(input.charAt(0)));
    return str + input.substring(1);
  }

  private boolean createPomFile(String pomPath, GenerateParam generateDto) throws IOException {
    Model model = getDefaultPom(generateDto);
    if (!initPomFile(pomPath)) {
      return false;
    }
    MavenXpp3Writer mavenXpp3Writer = new MavenXpp3Writer();
    try (Writer writer = new BufferedWriter(
        new OutputStreamWriter(new FileOutputStream(pomPath), StandardCharsets.UTF_8))) {
      mavenXpp3Writer.write(writer, model);
    }
    return true;
  }

  public boolean initPomFile(String path) throws IOException {
    if (StringUtils.isEmpty(path)) {
      return false;
    }
    File file = new File(path);
    if (!file.exists()) {
      return file.createNewFile();
    }
    return true;
  }

  private Model getDefaultPom(GenerateParam generateDto) {
    Model model = new Model();
    model.setModelVersion("4.0.0");
    model.setModelEncoding("utf-8");
    model.setGroupId(generateDto.getGroupId());
    model.setArtifactId(generateDto.getArtifactId());
    model.setVersion(generateDto.getVersion());
    model.setName(generateDto.getService());

    Parent parent = new Parent();
    parent.setGroupId("org.springframework.boot");
    parent.setArtifactId("spring-boot-starter-parent");
    parent.setVersion("2.3.0.RELEASE");
    model.setParent(parent);

    Dependency web = new Dependency();
    web.setArtifactId("spring-boot-starter-web");
    web.setGroupId("org.springframework.boot");
    model.addDependency(web);

    Build build = initBuild();
    model.setBuild(build);

    DistributionManagement distributionManagement = new DistributionManagement();
    DeploymentRepository deploymentRepository = new DeploymentRepository();
    deploymentRepository.setId("maven_remote");
    deploymentRepository.setUrl(generateDto.getMavenRepository());
    distributionManagement.setRepository(deploymentRepository);
    model.setDistributionManagement(distributionManagement);
    return model;
  }

  private Build initBuild() {
    Build build = new Build();
    List<Plugin> plugins = new ArrayList<>();
    Plugin compliePlugin = new Plugin();
    compliePlugin.setGroupId("org.apache.maven.plugins");
    compliePlugin.setArtifactId("maven-compiler-plugin");
    compliePlugin.setVersion("3.8.1");
    plugins.add(compliePlugin);

    Plugin sourcePlugin = new Plugin();
    sourcePlugin.setGroupId("org.apache.maven.plugins");
    sourcePlugin.setArtifactId("maven-source-plugin");
    sourcePlugin.setVersion("3.2.0");
    PluginExecution pluginExecution = new PluginExecution();
    pluginExecution.setId("attach-sources");
    pluginExecution.addGoal("jar");
    sourcePlugin.addExecution(pluginExecution);
    plugins.add(sourcePlugin);
    build.setPlugins(plugins);
    return build;
  }

  private boolean createProjectDir(String projectPath) throws IOException {
    File file = new File(projectPath);
    if (file.exists()) {
      FileUtils.cleanDirectory(file);
      return true;
    }
    boolean mkdirs = file.mkdirs();
    log.info("create project dir result = {}", mkdirs);
    return mkdirs;
  }

  private static void deleteQuietly(String path) {
    if (StringUtils.isBlank(path)) {
      return;
    }
    FileUtils.deleteQuietly(new File(path));
  }

  /**
   * 单条生成记录的进度状态。
   *
   * <p>每类通知都携带全量日志快照：必须传副本，不能把内部可变列表直接挂到事件上跨线程序列化</p>
   */
  private static class GenerateState {

    private final List<String> messages = new ArrayList<>();
    private final String masterIp;
    private final String clientIp;
    private final String logId;
    private long lastNotifyTime = 0L;

    private GenerateState(String masterIp, String clientIp, String logId) {
      this.masterIp = masterIp;
      this.clientIp = clientIp;
      this.logId = logId;
    }

    private synchronized boolean append(String message, ProcessStatus status) {
      messages.add(message);
      while (messages.size() > MAX_MESSAGE_COUNT) {
        messages.remove(0);
      }
      long now = System.currentTimeMillis();
      if (ProcessStatus.isCompleteStatus(status.getType())) {
        lastNotifyTime = now;
        return true;
      }
      //进度消息按时间窗节流，终态消息不受限制
      if (now - lastNotifyTime < PROGRESS_NOTIFY_INTERVAL_MILLIS) {
        return false;
      }
      lastNotifyTime = now;
      return true;
    }

    private synchronized List<String> snapshot() {
      return new ArrayList<>(messages);
    }

    private String getMasterIp() {
      return masterIp;
    }

    private String getClientIp() {
      return clientIp;
    }

    private String getLogId() {
      return logId;
    }
  }
}
