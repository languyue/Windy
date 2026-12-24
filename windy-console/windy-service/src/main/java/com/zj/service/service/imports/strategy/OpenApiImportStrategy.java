package com.zj.service.service.imports.strategy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.zj.common.enums.ApiType;
import com.zj.common.enums.Position;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.model.service.ApiParamModel;
import com.zj.contract.support.exception.CommonException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.support.json.ContractJson;
import com.zj.domain.entity.bo.service.ServiceApiBO;
import com.zj.domain.repository.service.IServiceApiCommandRepository;
import com.zj.plugin.loader.ParamValueType;
import com.zj.service.service.imports.IApiImportStrategy;
import com.zj.service.service.imports.ImportType;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import javax.lang.model.SourceVersion;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * OpenAPI 3.x 与 Swagger 2.0 文档导入（支持 JSON / YAML）。
 *
 * <p>文档中的 paths 会按 operation 的 tags 归入目录，未声明 tags 时回退到 info.title；
 * schema 的 $ref、allOf、嵌套对象与数组会展开为平台参数模型，可重复导入并按
 * resource + method 覆盖已有接口。</p>
 */
@Slf4j
@Component
public class OpenApiImportStrategy implements IApiImportStrategy {

    private static final String SPLIT_PREFIX = "_";
    private static final String HTTP_API_TYPE = "http";
    private static final String DEFAULT_SCHEMA_NAME = "Object";
    private static final List<String> HTTP_METHODS = Arrays.asList(
            "get", "post", "put", "delete", "patch", "head", "options");
    private static final Pattern URL_SCHEME_HOST_PATTERN =
            Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*://[^/]*(.*)$");
    private static final YAMLMapper YAML_MAPPER = new YAMLMapper();

    private final IServiceApiCommandRepository serviceApiRepository;
    private final UniqueIdService uniqueIdService;

    public OpenApiImportStrategy(IServiceApiCommandRepository serviceApiRepository,
                                 UniqueIdService uniqueIdService) {
        this.serviceApiRepository = serviceApiRepository;
        this.uniqueIdService = uniqueIdService;
    }

    @Override
    public String importType() {
        return ImportType.OpenApi.name();
    }

    @Override
    @Transactional
    public List<ServiceApiBO> importContent(String serviceId, String fileContent) {
        JsonNode root = parseContent(fileContent);
        boolean swagger2 = detectSwagger2(root);
        JsonNode pathsNode = root.get("paths");
        if (pathsNode == null || !pathsNode.isObject() || !pathsNode.fields().hasNext()) {
            throw formatError("未找到 paths 接口定义");
        }
        ImportContext context = new ImportContext(serviceId, root, swagger2,
                resolveBasePath(root, swagger2), getServiceExistApi(serviceId));
        Iterator<Map.Entry<String, JsonNode>> pathIterator = pathsNode.fields();
        while (pathIterator.hasNext()) {
            Map.Entry<String, JsonNode> pathEntry = pathIterator.next();
            JsonNode pathItem = deref(pathEntry.getValue(), context);
            if (!pathItem.isObject()) {
                continue;
            }
            Map<String, JsonNode> pathParams = collectParameters(pathItem.get("parameters"), context);
            for (String method : HTTP_METHODS) {
                JsonNode operation = pathItem.get(method);
                if (operation == null || !operation.isObject()) {
                    continue;
                }
                try {
                    importOperation(context, pathEntry.getKey(), method, operation, pathParams);
                } catch (Exception e) {
                    log.warn("import openapi operation failed path={} method={}", pathEntry.getKey(), method, e);
                }
            }
        }
        return context.savedApis;
    }

    private JsonNode parseContent(String fileContent) {
        String content = fileContent == null ? "" : fileContent;
        if (content.startsWith("\uFEFF")) {
            content = content.substring(1);
        }
        String trimmed = content.trim();
        if (trimmed.isEmpty()) {
            throw formatError("文件内容为空");
        }
        JsonNode root;
        try {
            if (trimmed.startsWith("{")) {
                root = ContractJson.readTree(trimmed);
            } else {
                root = YAML_MAPPER.readTree(trimmed);
            }
        } catch (Exception e) {
            log.info("parse openapi file failed", e);
            throw formatError("文件不是合法的 JSON 或 YAML 格式");
        }
        if (root == null || !root.isObject()) {
            throw formatError("文件根节点必须为对象");
        }
        return root;
    }

    private boolean detectSwagger2(JsonNode root) {
        String openapi = text(root, "openapi");
        if (openapi != null && openapi.startsWith("3")) {
            return false;
        }
        String swagger = text(root, "swagger");
        if (swagger != null && swagger.startsWith("2")) {
            return true;
        }
        throw formatError("未识别到版本信息，仅支持 OpenAPI 3.x 或 Swagger 2.0 文档");
    }

    private String resolveBasePath(JsonNode root, boolean swagger2) {
        if (swagger2) {
            return normalizeBasePath(text(root, "basePath"));
        }
        JsonNode servers = root.get("servers");
        if (servers == null || !servers.isArray() || servers.size() == 0) {
            return "";
        }
        JsonNode server = servers.get(0);
        if (server == null || !server.isObject()) {
            return "";
        }
        String url = text(server, "url");
        if (StringUtils.isBlank(url)) {
            return "";
        }
        url = replaceServerVariables(url, server.get("variables"));
        return normalizeBasePath(extractUrlPath(url));
    }

    private String replaceServerVariables(String url, JsonNode variables) {
        String result = url;
        if (variables == null || !variables.isObject()) {
            return result;
        }
        Iterator<Map.Entry<String, JsonNode>> iterator = variables.fields();
        while (iterator.hasNext()) {
            Map.Entry<String, JsonNode> entry = iterator.next();
            String defaultValue = text(entry.getValue(), "default");
            if (defaultValue != null) {
                result = result.replace("{" + entry.getKey() + "}", defaultValue);
            }
        }
        return result;
    }

    private String extractUrlPath(String url) {
        if (url == null) {
            return "";
        }
        String value = url.trim();
        int queryIndex = value.indexOf('?');
        if (queryIndex >= 0) {
            value = value.substring(0, queryIndex);
        }
        int fragmentIndex = value.indexOf('#');
        if (fragmentIndex >= 0) {
            value = value.substring(0, fragmentIndex);
        }
        if (value.startsWith("//")) {
            int slashIndex = value.indexOf('/', 2);
            return slashIndex >= 0 ? value.substring(slashIndex) : "";
        }
        Matcher matcher = URL_SCHEME_HOST_PATTERN.matcher(value);
        if (matcher.matches()) {
            return matcher.group(1);
        }
        return value;
    }

    private String normalizeBasePath(String basePath) {
        if (basePath == null) {
            return "";
        }
        String path = basePath.trim();
        if (path.isEmpty() || "/".equals(path)) {
            return "";
        }
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        while (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }

    private String buildResource(String basePath, String path) {
        String normalizedPath = path == null ? "" : path.trim();
        if (normalizedPath.isEmpty()) {
            normalizedPath = "/";
        }
        if (!normalizedPath.startsWith("/")) {
            normalizedPath = "/" + normalizedPath;
        }
        String resource = basePath + normalizedPath;
        if (resource.length() > 1 && resource.endsWith("/")) {
            resource = resource.substring(0, resource.length() - 1);
        }
        return resource;
    }

    private void importOperation(ImportContext context, String path, String method, JsonNode operation,
                                 Map<String, JsonNode> pathParams) {
        Map<String, JsonNode> paramMap = new LinkedHashMap<>(pathParams);
        paramMap.putAll(collectParameters(operation.get("parameters"), context));

        List<ApiParamModel> requestParams = new ArrayList<>();
        Map<String, String> headerMap = new LinkedHashMap<>();
        for (JsonNode paramNode : paramMap.values()) {
            addParameter(context, paramNode, requestParams, headerMap);
        }
        if (!context.swagger2) {
            JsonNode requestBody = deref(operation.get("requestBody"), context);
            if (requestBody.isObject()) {
                requestParams.addAll(convertRequestBody(requestBody, context));
            }
        }
        List<ApiParamModel> responseParams = convertResponses(context, operation.get("responses"));

        String apiName = firstNonBlank(text(operation, "summary"), text(operation, "operationId"),
                method.toUpperCase(Locale.ROOT) + " " + path);
        String description = firstNonBlank(text(operation, "description"), apiName);
        ServiceApiBO dir = getOrCreateDir(context, resolveTag(operation, context));

        ServiceApiBO serviceApi = new ServiceApiBO();
        serviceApi.setApiId(uniqueIdService.getUniqueId());
        serviceApi.setApiType(ApiType.API.getType());
        serviceApi.setApiName(apiName);
        serviceApi.setDescription(description);
        serviceApi.setMethod(method.toUpperCase(Locale.ROOT));
        serviceApi.setResource(buildResource(context.basePath, path));
        serviceApi.setServiceId(context.serviceId);
        serviceApi.setParentId(dir.getApiId());
        serviceApi.setType(HTTP_API_TYPE);
        serviceApi.setRequestParams(requestParams);
        serviceApi.setResponseParams(responseParams);
        if (!headerMap.isEmpty()) {
            serviceApi.setHeader(headerMap);
        }
        if (saveOrUpdateApi(apiName, context.existApiMap, serviceApi)) {
            context.savedApis.add(serviceApi);
        }
    }

    private ServiceApiBO getOrCreateDir(ImportContext context, String tag) {
        ServiceApiBO cached = context.dirCache.get(tag);
        if (Objects.nonNull(cached)) {
            return cached;
        }
        ServiceApiBO dir = new ServiceApiBO();
        dir.setApiId(uniqueIdService.getUniqueId());
        dir.setApiName(tag);
        dir.setApiType(ApiType.DIR.getType());
        dir.setServiceId(context.serviceId);
        boolean saved = saveOrUpdateApi(tag, context.existApiMap, dir);
        context.existApiMap.put(getCompareKey(false, null, null, tag), dir);
        context.dirCache.put(tag, dir);
        if (saved) {
            context.savedApis.add(dir);
        }
        return dir;
    }

    private String resolveTag(JsonNode operation, ImportContext context) {
        JsonNode tags = operation.get("tags");
        if (tags != null && tags.isArray()) {
            for (JsonNode tag : tags) {
                if (tag != null && tag.isTextual() && StringUtils.isNotBlank(tag.asText())) {
                    return tag.asText().trim();
                }
            }
        }
        String title = text(context.root.get("info"), "title");
        if (StringUtils.isNotBlank(title)) {
            return title;
        }
        return context.swagger2 ? "Swagger" : "OpenAPI";
    }

    private Map<String, JsonNode> collectParameters(JsonNode paramsNode, ImportContext context) {
        Map<String, JsonNode> result = new LinkedHashMap<>();
        if (paramsNode == null || !paramsNode.isArray()) {
            return result;
        }
        for (JsonNode rawParam : paramsNode) {
            JsonNode param = deref(rawParam, context);
            if (!param.isObject()) {
                continue;
            }
            String name = text(param, "name");
            String in = text(param, "in");
            if (StringUtils.isBlank(name) || StringUtils.isBlank(in)) {
                continue;
            }
            result.put(name + "|" + in.toLowerCase(Locale.ROOT), param);
        }
        return result;
    }

    private void addParameter(ImportContext context, JsonNode paramNode, List<ApiParamModel> requestParams,
                              Map<String, String> headerMap) {
        String name = text(paramNode, "name");
        String in = text(paramNode, "in");
        if (StringUtils.isBlank(name) || StringUtils.isBlank(in)) {
            return;
        }
        String location = in.trim().toLowerCase(Locale.ROOT);
        if (context.swagger2 && "body".equals(location)) {
            JsonNode schema = paramNode.get("schema");
            if (schema != null && schema.isObject()) {
                requestParams.addAll(buildBodyParams(context, schema, paramNode.path("required").asBoolean(false),
                        name, text(paramNode, "description")));
            }
            return;
        }
        String position = resolvePosition(location);
        if (position == null) {
            return;
        }
        JsonNode schema = resolveParameterSchema(paramNode, context);
        boolean required = "path".equals(location) || paramNode.path("required").asBoolean(false);
        String fallbackClassName = capitalizeIdentifier(sanitizeIdentifier(name, "Param"));
        ApiParamModel param = buildParam(name, fallbackClassName, schema, required, position,
                text(paramNode, "description"), context);
        if (param == null) {
            return;
        }
        requestParams.add(param);
        if (Position.Header.name().equals(position)) {
            headerMap.put(name, resolveHeaderValue(paramNode, schema));
        }
    }

    private String resolvePosition(String location) {
        switch (location) {
            case "path":
                return Position.Path.name();
            case "query":
                return Position.Query.name();
            case "header":
                return Position.Header.name();
            case "formdata":
                return Position.Body.name();
            default:
                return null;
        }
    }

    private JsonNode resolveParameterSchema(JsonNode paramNode, ImportContext context) {
        if (context.swagger2) {
            return paramNode;
        }
        JsonNode schema = paramNode.get("schema");
        if (schema != null && schema.isObject()) {
            return schema;
        }
        JsonNode contentSchema = firstContentSchema(paramNode.get("content"));
        return contentSchema != null ? contentSchema : MissingNode.getInstance();
    }

    private String resolveHeaderValue(JsonNode paramNode, JsonNode schema) {
        String value = rawText(paramNode, "example");
        if (value == null) {
            value = rawText(paramNode, "default");
        }
        if (value == null && schema != null && schema.isObject()) {
            value = rawText(schema, "example");
            if (value == null) {
                value = rawText(schema, "default");
            }
        }
        return value == null ? "" : value;
    }

    private List<ApiParamModel> convertRequestBody(JsonNode requestBody, ImportContext context) {
        JsonNode schema = firstContentSchema(requestBody.get("content"));
        if (schema == null) {
            return Collections.emptyList();
        }
        boolean required = requestBody.path("required").asBoolean(false);
        return buildBodyParams(context, schema, required, "body", text(requestBody, "description"));
    }

    private List<ApiParamModel> buildBodyParams(ImportContext context, JsonNode rawSchema, boolean required,
                                                String fallbackName, String description) {
        if (rawSchema == null || !rawSchema.isObject()) {
            return Collections.emptyList();
        }
        JsonNode resolved = deref(rawSchema, context);
        if (!resolved.isObject()) {
            return Collections.emptyList();
        }
        JsonNode schema = mergeAllOf(resolved, context);
        JsonNode unionBranch = pickUnionBranch(schema, context);
        if (schemaType(schema) == null && unionBranch != null) {
            JsonNode branchResolved = deref(unionBranch, context);
            if (branchResolved.isObject()) {
                schema = mergeAllOf(branchResolved, context);
            }
        }
        if (!schema.isObject()) {
            return Collections.emptyList();
        }
        if ("object".equals(schemaType(schema)) && hasProperties(schema)) {
            String refKey = refText(rawSchema);
            if (refKey != null && !context.refStack.add(refKey)) {
                return Collections.emptyList();
            }
            try {
                List<ApiParamModel> children = buildObjectChildren(schema, Position.Body.name(), context);
                if (!children.isEmpty()) {
                    return children;
                }
            } finally {
                if (refKey != null) {
                    context.refStack.remove(refKey);
                }
            }
        }
        ApiParamModel param = buildParam(StringUtils.isBlank(fallbackName) ? "body" : fallbackName, "Body",
                rawSchema, required, Position.Body.name(), description, context);
        return param == null ? Collections.emptyList() : Collections.singletonList(param);
    }

    private List<ApiParamModel> convertResponses(ImportContext context, JsonNode responsesNode) {
        if (responsesNode == null || !responsesNode.isObject() || responsesNode.size() == 0) {
            return Collections.emptyList();
        }
        JsonNode responseNode = pickResponse(responsesNode, context);
        if (responseNode == null) {
            return Collections.emptyList();
        }
        JsonNode schemaNode = context.swagger2 ? responseNode.get("schema")
                : firstContentSchema(responseNode.get("content"));
        if (schemaNode == null || !schemaNode.isObject()) {
            return Collections.emptyList();
        }
        JsonNode resolved = deref(schemaNode, context);
        if (!resolved.isObject()) {
            return Collections.emptyList();
        }
        JsonNode schema = mergeAllOf(resolved, context);
        JsonNode unionBranch = pickUnionBranch(schema, context);
        if (schemaType(schema) == null && unionBranch != null) {
            JsonNode branchResolved = deref(unionBranch, context);
            if (branchResolved.isObject()) {
                schema = mergeAllOf(branchResolved, context);
            }
        }
        if (!schema.isObject()) {
            return Collections.emptyList();
        }
        if ("object".equals(schemaType(schema)) && hasProperties(schema)) {
            String refKey = refText(schemaNode);
            if (refKey != null && !context.refStack.add(refKey)) {
                return Collections.emptyList();
            }
            try {
                List<ApiParamModel> children = buildObjectChildren(schema, null, context);
                if (!children.isEmpty()) {
                    return children;
                }
            } finally {
                if (refKey != null) {
                    context.refStack.remove(refKey);
                }
            }
        }
        ApiParamModel param = buildParam("data", "Response", schemaNode, false, null,
                text(responseNode, "description"), context);
        return param == null ? Collections.emptyList() : Collections.singletonList(param);
    }

    private JsonNode pickResponse(JsonNode responsesNode, ImportContext context) {
        JsonNode target = responsesNode.get("200");
        if (target == null) {
            Iterator<String> fieldNames = responsesNode.fieldNames();
            while (fieldNames.hasNext()) {
                String code = fieldNames.next();
                if (code != null && code.toUpperCase(Locale.ROOT).startsWith("2")) {
                    target = responsesNode.get(code);
                    break;
                }
            }
        }
        if (target == null) {
            target = responsesNode.get("default");
        }
        if (target == null) {
            Iterator<JsonNode> elements = responsesNode.elements();
            if (elements.hasNext()) {
                target = elements.next();
            }
        }
        if (target == null) {
            return null;
        }
        JsonNode resolved = deref(target, context);
        return resolved.isObject() ? resolved : null;
    }

    private JsonNode firstContentSchema(JsonNode contentNode) {
        if (contentNode == null || !contentNode.isObject() || contentNode.size() == 0) {
            return null;
        }
        JsonNode firstMedia = null;
        JsonNode jsonMedia = null;
        JsonNode formMedia = null;
        Iterator<Map.Entry<String, JsonNode>> iterator = contentNode.fields();
        while (iterator.hasNext()) {
            Map.Entry<String, JsonNode> entry = iterator.next();
            if (firstMedia == null) {
                firstMedia = entry.getValue();
            }
            String mediaType = entry.getKey().toLowerCase(Locale.ROOT);
            if (jsonMedia == null && mediaType.contains("json")) {
                jsonMedia = entry.getValue();
            }
            if (formMedia == null && (mediaType.contains("form") || mediaType.contains("multipart"))) {
                formMedia = entry.getValue();
            }
        }
        JsonNode media = jsonMedia != null ? jsonMedia : (formMedia != null ? formMedia : firstMedia);
        if (media == null || !media.isObject()) {
            return null;
        }
        JsonNode schema = media.get("schema");
        return schema != null && schema.isObject() ? schema : null;
    }

    private ApiParamModel buildParam(String rawName, String fallbackClassName, JsonNode rawSchema, boolean required,
                                     String position, String descriptionOverride, ImportContext context) {
        String paramKey = sanitizeIdentifier(rawName, "field");
        String refKey = refText(rawSchema);
        String description = descriptionOverride;
        if (description == null && rawSchema != null && rawSchema.isObject()) {
            description = text(rawSchema, "description");
        }
        JsonNode resolved = deref(rawSchema, context);
        if (!resolved.isObject()) {
            if (refKey != null) {
                String className = sanitizeIdentifier(extractRefName(refKey), DEFAULT_SCHEMA_NAME);
                return buildObjectParam(paramKey, null, className, MissingNode.getInstance(), required, position,
                        description, context);
            }
            return simpleParam(paramKey, ParamValueType.String.name(), required, position, description);
        }
        JsonNode schema = mergeAllOf(resolved, context);
        if (!schema.isObject()) {
            return simpleParam(paramKey, ParamValueType.String.name(), required, position, description);
        }
        if (schemaType(schema) == null) {
            JsonNode unionBranch = pickUnionBranch(schema, context);
            if (unionBranch != null) {
                if (refKey == null) {
                    String branchRef = refText(unionBranch);
                    if (branchRef != null) {
                        refKey = branchRef;
                        if (descriptionOverride == null) {
                            description = text(unionBranch, "description");
                        }
                    }
                }
                JsonNode branchResolved = deref(unionBranch, context);
                if (branchResolved.isObject()) {
                    schema = mergeAllOf(branchResolved, context);
                }
            }
        }
        if (description == null) {
            description = text(schema, "description");
        }
        String type = schemaType(schema);
        if (type == null) {
            type = "string";
        }
        switch (type) {
            case "integer": {
                String format = text(schema, "format");
                String valueType = "int64".equalsIgnoreCase(format)
                        ? ParamValueType.Long.name() : ParamValueType.Integer.name();
                return simpleParam(paramKey, valueType, required, position, description);
            }
            case "number": {
                String format = text(schema, "format");
                String valueType = "float".equalsIgnoreCase(format)
                        ? ParamValueType.Float.name() : ParamValueType.Double.name();
                return simpleParam(paramKey, valueType, required, position, description);
            }
            case "boolean":
                return simpleParam(paramKey, ParamValueType.Boolean.name(), required, position, description);
            case "array":
                return buildArrayParam(paramKey, schema, required, position, description, context);
            case "object": {
                String refName = refKey != null ? extractRefName(refKey) : null;
                String className = resolveObjectClassName(refName, schema, fallbackClassName);
                return buildObjectParam(paramKey, refKey, className, schema, required, position, description,
                        context);
            }
            case "string":
            case "file":
            default:
                return simpleParam(paramKey, ParamValueType.String.name(), required, position, description);
        }
    }

    private ApiParamModel buildArrayParam(String paramKey, JsonNode schema, boolean required, String position,
                                          String description, ImportContext context) {
        ApiParamModel param = simpleParam(paramKey, ParamValueType.Array.name(), required, position, description);
        // 模板中数组字段以 java.util.List 承载，objectName 直接作为生成代码的类型
        param.setObjectName("List");
        JsonNode itemsNode = schema.get("items");
        if (itemsNode == null || !itemsNode.isObject()) {
            return param;
        }
        ApiParamModel itemParam = buildParam("item", capitalizeIdentifier(paramKey) + "Item", itemsNode,
                required, position, null, context);
        if (itemParam != null && (ParamValueType.Object.name().equals(itemParam.getType())
                || ParamValueType.Array.name().equals(itemParam.getType()))) {
            param.setChildren(Collections.singletonList(itemParam));
        }
        return param;
    }

    private ApiParamModel buildObjectParam(String paramKey, String refKey, String className, JsonNode schema,
                                           boolean required, String position, String description,
                                           ImportContext context) {
        ApiParamModel param = simpleParam(paramKey, ParamValueType.Object.name(), required, position, description);
        param.setObjectName(className);
        if (!schema.isObject()) {
            return param;
        }
        JsonNode additionalProperties = schema.get("additionalProperties");
        if (!hasProperties(schema) && additionalProperties != null && additionalProperties.isObject()) {
            param.setType(ParamValueType.Map.name());
            param.setObjectName(ParamValueType.Map.name());
            return param;
        }
        if (refKey != null) {
            if (!context.refStack.add(refKey)) {
                return param;
            }
        }
        try {
            List<ApiParamModel> children = buildObjectChildren(schema, position, context);
            if (!children.isEmpty()) {
                param.setChildren(children);
            }
        } finally {
            if (refKey != null) {
                context.refStack.remove(refKey);
            }
        }
        return param;
    }

    private List<ApiParamModel> buildObjectChildren(JsonNode schema, String position, ImportContext context) {
        JsonNode properties = schema.get("properties");
        if (properties == null || !properties.isObject() || properties.size() == 0) {
            return Collections.emptyList();
        }
        Set<String> requiredFields = readRequired(schema);
        List<ApiParamModel> children = new ArrayList<>();
        Iterator<Map.Entry<String, JsonNode>> iterator = properties.fields();
        while (iterator.hasNext()) {
            Map.Entry<String, JsonNode> entry = iterator.next();
            String fieldName = entry.getKey();
            String fallbackClassName = capitalizeIdentifier(sanitizeIdentifier(fieldName, "Field"));
            ApiParamModel child = buildParam(fieldName, fallbackClassName, entry.getValue(),
                    requiredFields.contains(fieldName), position, null, context);
            if (child != null) {
                children.add(child);
            }
        }
        return children;
    }

    private ApiParamModel simpleParam(String paramKey, String type, boolean required, String position,
                                      String description) {
        ApiParamModel param = new ApiParamModel();
        param.setParamKey(paramKey);
        param.setType(type);
        param.setObjectName(type);
        param.setRequired(required);
        param.setPosition(position);
        if (StringUtils.isNotBlank(description)) {
            param.setDescription(description);
        }
        return param;
    }

    private JsonNode deref(JsonNode node, ImportContext context) {
        JsonNode current = node;
        Set<String> visited = new HashSet<>();
        while (current != null && current.isObject()) {
            String ref = refText(current);
            if (ref == null) {
                return current;
            }
            if (!ref.startsWith("#/")) {
                log.debug("can not resolve external ref={}", ref);
                return MissingNode.getInstance();
            }
            if (!visited.add(ref)) {
                return MissingNode.getInstance();
            }
            JsonNode target = context.root.at(ref.substring(1));
            if (target == null || target.isMissingNode()) {
                log.debug("can not find ref={}", ref);
                return MissingNode.getInstance();
            }
            current = target;
        }
        return current == null ? MissingNode.getInstance() : current;
    }

    private JsonNode mergeAllOf(JsonNode schema, ImportContext context) {
        return mergeAllOf(schema, context, new HashSet<>());
    }

    private JsonNode mergeAllOf(JsonNode schema, ImportContext context, Set<String> visitedRefs) {
        if (schema == null || !schema.isObject()) {
            return MissingNode.getInstance();
        }
        String originalRef = refText(schema);
        if (originalRef != null && !visitedRefs.add(originalRef)) {
            return MissingNode.getInstance();
        }
        JsonNode resolved = deref(schema, context);
        if (!resolved.isObject()) {
            return resolved;
        }
        JsonNode allOf = resolved.get("allOf");
        if (allOf == null || !allOf.isArray() || allOf.size() == 0) {
            return resolved;
        }
        ObjectNode merged = ContractJson.mapper().createObjectNode();
        ObjectNode properties = ContractJson.mapper().createObjectNode();
        Set<String> required = new LinkedHashSet<>();
        copySchemaAttributes(resolved, merged, properties, required);
        for (JsonNode branch : allOf) {
            JsonNode branchSchema = mergeAllOf(branch, context, visitedRefs);
            if (branchSchema != null && branchSchema.isObject()) {
                copySchemaAttributes(branchSchema, merged, properties, required);
            }
        }
        merged.set("properties", properties);
        if (!required.isEmpty()) {
            ArrayNode requiredNode = merged.putArray("required");
            required.forEach(requiredNode::add);
        }
        return merged;
    }

    private void copySchemaAttributes(JsonNode source, ObjectNode target, ObjectNode properties,
                                      Set<String> required) {
        if (source == null || !source.isObject()) {
            return;
        }
        copyIfAbsent(source, target, "type");
        copyIfAbsent(source, target, "description");
        copyIfAbsent(source, target, "title");
        copyIfAbsent(source, target, "additionalProperties");
        copyIfAbsent(source, target, "format");
        JsonNode sourceProperties = source.get("properties");
        if (sourceProperties != null && sourceProperties.isObject()) {
            sourceProperties.fields().forEachRemaining(entry -> properties.set(entry.getKey(), entry.getValue()));
        }
        required.addAll(readRequired(source));
    }

    private void copyIfAbsent(JsonNode source, ObjectNode target, String field) {
        if (!target.has(field) && source.has(field)) {
            target.set(field, source.get(field));
        }
    }

    private Set<String> readRequired(JsonNode schema) {
        Set<String> required = new LinkedHashSet<>();
        if (schema == null || !schema.isObject()) {
            return required;
        }
        JsonNode requiredNode = schema.get("required");
        if (requiredNode == null || !requiredNode.isArray()) {
            return required;
        }
        for (JsonNode item : requiredNode) {
            if (item != null && item.isTextual()) {
                required.add(item.asText());
            }
        }
        return required;
    }

    private String schemaType(JsonNode schema) {
        if (schema == null || !schema.isObject()) {
            return null;
        }
        JsonNode typeNode = schema.get("type");
        if (typeNode != null) {
            if (typeNode.isTextual()) {
                String type = typeNode.asText();
                return "null".equalsIgnoreCase(type) ? null : type;
            }
            if (typeNode.isArray()) {
                for (JsonNode item : typeNode) {
                    if (item != null && item.isTextual() && !"null".equalsIgnoreCase(item.asText())) {
                        return item.asText();
                    }
                }
                return null;
            }
        }
        if (schemaTypeFieldObject(schema)) {
            return "object";
        }
        JsonNode items = schema.get("items");
        if (items != null && items.isObject()) {
            return "array";
        }
        JsonNode enumNode = schema.get("enum");
        if (enumNode != null && enumNode.isArray() && enumNode.size() > 0) {
            JsonNode first = enumNode.get(0);
            if (first != null) {
                if (first.isBoolean()) {
                    return "boolean";
                }
                if (first.isIntegralNumber()) {
                    return "integer";
                }
                if (first.isNumber()) {
                    return "number";
                }
            }
            return "string";
        }
        return null;
    }

    private boolean schemaTypeFieldObject(JsonNode schema) {
        JsonNode properties = schema.get("properties");
        if (properties != null && properties.isObject()) {
            return true;
        }
        JsonNode additionalProperties = schema.get("additionalProperties");
        if (additionalProperties != null && additionalProperties.isObject()) {
            return true;
        }
        JsonNode allOf = schema.get("allOf");
        return allOf != null && allOf.isArray();
    }

    private JsonNode pickUnionBranch(JsonNode schema, ImportContext context) {
        if (schema == null || !schema.isObject()) {
            return null;
        }
        JsonNode unionNode = schema.get("oneOf");
        if (unionNode == null || !unionNode.isArray()) {
            unionNode = schema.get("anyOf");
        }
        if (unionNode == null || !unionNode.isArray() || unionNode.size() == 0) {
            return null;
        }
        JsonNode fallback = null;
        for (JsonNode branch : unionNode) {
            if (branch == null || !branch.isObject()) {
                continue;
            }
            if (fallback == null) {
                fallback = branch;
            }
            JsonNode resolvedBranch = deref(branch, context);
            if (!resolvedBranch.isObject() || isNullSchema(resolvedBranch)) {
                continue;
            }
            JsonNode merged = mergeAllOf(resolvedBranch, context);
            if (merged.isObject() && "object".equals(schemaType(merged))) {
                return branch;
            }
        }
        return fallback;
    }

    private boolean isNullSchema(JsonNode schema) {
        if (schema == null || !schema.isObject()) {
            return false;
        }
        JsonNode typeNode = schema.get("type");
        if (typeNode == null) {
            return false;
        }
        if (typeNode.isTextual()) {
            return "null".equalsIgnoreCase(typeNode.asText());
        }
        if (typeNode.isArray() && typeNode.size() > 0) {
            for (JsonNode item : typeNode) {
                if (item == null || !item.isTextual() || !"null".equalsIgnoreCase(item.asText())) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    private boolean hasProperties(JsonNode schema) {
        JsonNode properties = schema.get("properties");
        return properties != null && properties.isObject() && properties.size() > 0;
    }

    private String resolveObjectClassName(String refName, JsonNode schema, String fallbackClassName) {
        if (StringUtils.isNotBlank(refName)) {
            return sanitizeIdentifier(refName, DEFAULT_SCHEMA_NAME);
        }
        String title = text(schema, "title");
        if (StringUtils.isNotBlank(title)) {
            return sanitizeIdentifier(title, DEFAULT_SCHEMA_NAME);
        }
        if (StringUtils.isNotBlank(fallbackClassName)) {
            return sanitizeIdentifier(fallbackClassName, DEFAULT_SCHEMA_NAME);
        }
        return DEFAULT_SCHEMA_NAME;
    }

    private String sanitizeIdentifier(String raw, String fallback) {
        if (raw == null) {
            return fallback;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return fallback;
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < trimmed.length(); i++) {
            char current = trimmed.charAt(i);
            boolean valid = i == 0 ? Character.isJavaIdentifierStart(current)
                    : Character.isJavaIdentifierPart(current);
            builder.append(valid ? current : '_');
        }
        String result = builder.toString();
        if (result.isEmpty()) {
            return fallback;
        }
        int guard = 0;
        while ((SourceVersion.isKeyword(result) || !SourceVersion.isIdentifier(result)) && guard < 5) {
            result = "_" + result + "_";
            guard++;
        }
        if (SourceVersion.isKeyword(result) || !SourceVersion.isIdentifier(result)) {
            return fallback;
        }
        return result;
    }

    private String capitalizeIdentifier(String value) {
        if (StringUtils.isBlank(value)) {
            return value;
        }
        return Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

    private String refText(JsonNode node) {
        if (node == null || !node.isObject()) {
            return null;
        }
        JsonNode refNode = node.get("$ref");
        if (refNode == null || !refNode.isTextual()) {
            return null;
        }
        String ref = refNode.asText();
        return StringUtils.isBlank(ref) ? null : ref.trim();
    }

    private String extractRefName(String ref) {
        if (ref == null) {
            return null;
        }
        int index = ref.lastIndexOf('/');
        String name = index >= 0 ? ref.substring(index + 1) : ref;
        name = name.replace("~1", "/").replace("~0", "~");
        return name.isEmpty() ? null : name;
    }

    private String text(JsonNode node, String field) {
        String value = rawText(node, field);
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String rawText(JsonNode node, String field) {
        if (node == null || !node.isObject()) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || value.isMissingNode() || !value.isValueNode()) {
            return null;
        }
        return value.asText();
    }

    private String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (StringUtils.isNotBlank(value)) {
                return value.trim();
            }
        }
        return null;
    }

    private Map<String, ServiceApiBO> getServiceExistApi(String serviceId) {
        List<ServiceApiBO> apiList = serviceApiRepository.getApiByService(serviceId);
        if (CollectionUtils.isEmpty(apiList)) {
            return new HashMap<>();
        }
        return apiList.stream().collect(Collectors.toMap(
                api -> getCompareKey(api.isApi(), api.getResource(), api.getMethod(), api.getApiName()),
                api -> api, (first, second) -> first));
    }

    public String getCompareKey(boolean isApi, String resource, String method, String apiName) {
        if (!isApi) {
            return apiName;
        }
        String normalizedMethod = method == null ? "" : method.trim().toUpperCase(Locale.ROOT);
        return resource + SPLIT_PREFIX + normalizedMethod;
    }

    private boolean saveOrUpdateApi(String apiName, Map<String, ServiceApiBO> serviceExistApi,
                                    ServiceApiBO serviceApiBO) {
        String compareKey = getCompareKey(serviceApiBO.isApi(), serviceApiBO.getResource(),
                serviceApiBO.getMethod(), apiName);
        ServiceApiBO existApi = serviceExistApi.get(compareKey);
        if (Objects.isNull(existApi)) {
            boolean result = serviceApiRepository.saveApi(serviceApiBO);
            log.info("create openapi api name={} resource={} method={} result={}", apiName,
                    serviceApiBO.getResource(), serviceApiBO.getMethod(), result);
            if (result) {
                serviceExistApi.put(compareKey, serviceApiBO);
            }
            return result;
        }
        serviceApiBO.setApiId(existApi.getApiId());
        // 重复导入时保留已有的代码生成配置，避免覆盖用户填写的信息
        if (StringUtils.isNotBlank(existApi.getClassName())) {
            serviceApiBO.setClassName(existApi.getClassName());
        }
        if (StringUtils.isNotBlank(existApi.getClassMethod())) {
            serviceApiBO.setClassMethod(existApi.getClassMethod());
        }
        if (StringUtils.isNotBlank(existApi.getBodyClass())) {
            serviceApiBO.setBodyClass(existApi.getBodyClass());
        }
        if (StringUtils.isNotBlank(existApi.getResultClass())) {
            serviceApiBO.setResultClass(existApi.getResultClass());
        }
        if (Objects.nonNull(existApi.getStatus())) {
            serviceApiBO.setStatus(existApi.getStatus());
        }
        boolean result = serviceApiRepository.updateApi(serviceApiBO);
        log.info("update openapi api name={} resource={} method={} result={}", apiName,
                serviceApiBO.getResource(), serviceApiBO.getMethod(), result);
        if (result) {
            serviceExistApi.put(compareKey, serviceApiBO);
        }
        return result;
    }

    private CommonException formatError(String reason) {
        return new CommonException(ErrorCode.SERVICE_API_IMPORT_FORMAT_INVALID, reason);
    }

    private static class ImportContext {
        private final String serviceId;
        private final JsonNode root;
        private final boolean swagger2;
        private final String basePath;
        private final Map<String, ServiceApiBO> existApiMap;
        private final Map<String, ServiceApiBO> dirCache = new HashMap<>();
        private final Set<String> refStack = new HashSet<>();
        private final List<ServiceApiBO> savedApis = new ArrayList<>();

        private ImportContext(String serviceId, JsonNode root, boolean swagger2, String basePath,
                              Map<String, ServiceApiBO> existApiMap) {
            this.serviceId = serviceId;
            this.root = root;
            this.swagger2 = swagger2;
            this.basePath = basePath;
            this.existApiMap = existApiMap;
        }
    }
}
