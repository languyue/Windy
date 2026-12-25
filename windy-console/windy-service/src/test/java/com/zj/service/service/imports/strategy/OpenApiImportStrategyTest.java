package com.zj.service.service.imports.strategy;

import com.zj.common.enums.ApiType;
import com.zj.common.enums.Position;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.model.service.ApiParamModel;
import com.zj.contract.support.exception.CommonException;
import com.zj.domain.entity.bo.service.ServiceApiBO;
import com.zj.domain.repository.service.IServiceApiCommandRepository;
import com.zj.plugin.loader.ParamValueType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * OpenAPI 3.x / Swagger 2.0 导入回归：
 *
 * <ul>
 *   <li>OpenAPI 3 JSON：servers 前缀、$ref、嵌套对象、数组、query/path/header 参数、requestBody 与响应展开</li>
 *   <li>Swagger 2 YAML：basePath、definitions、formData、file 类型与循环引用不栈溢出</li>
 *   <li>重复导入按 resource + method 覆盖已有接口并保留代码生成配置</li>
 *   <li>非法文档返回统一格式错误</li>
 * </ul>
 *
 * @author guyuelan
 */
public class OpenApiImportStrategyTest {

  private StubServiceApiRepository repository;
  private OpenApiImportStrategy strategy;

  @BeforeEach
  void setUp() {
    repository = new StubServiceApiRepository();
    strategy = new OpenApiImportStrategy(repository, new UniqueIdService());
  }

  @Test
  void shouldImportOpenApi3JsonWithRefNestedArrayAndParams() {
    String json = String.join("\n",
        "{",
        "  \"openapi\": \"3.0.3\",",
        "  \"info\": {\"title\": \"用户中心\"},",
        "  \"servers\": [{\"url\": \"https://api.example.com/v1\"}],",
        "  \"paths\": {",
        "    \"/users/{id}\": {",
        "      \"get\": {",
        "        \"tags\": [\"用户\"],",
        "        \"summary\": \"查询用户\",",
        "        \"parameters\": [",
        "          {\"name\": \"id\", \"in\": \"path\", \"required\": true, \"schema\": {\"type\": \"string\"}},",
        "          {\"name\": \"verbose\", \"in\": \"query\", \"schema\": {\"type\": \"boolean\"}},",
        "          {\"name\": \"Authorization\", \"in\": \"header\", \"required\": true,",
        "            \"schema\": {\"type\": \"string\"}}",
        "        ],",
        "        \"responses\": {",
        "          \"200\": {",
        "            \"description\": \"ok\",",
        "            \"content\": {\"application/json\": {\"schema\": {\"$ref\":",
        "              \"#/components/schemas/UserResponse\"}}}",
        "          }",
        "        }",
        "      }",
        "    },",
        "    \"/users\": {",
        "      \"post\": {",
        "        \"tags\": [\"用户\"],",
        "        \"operationId\": \"createUser\",",
        "        \"requestBody\": {",
        "          \"required\": true,",
        "          \"content\": {\"application/json\": {\"schema\": {\"$ref\":",
        "            \"#/components/schemas/User\"}}}",
        "        },",
        "        \"responses\": {",
        "          \"201\": {\"description\": \"created\", \"content\": {\"application/json\":",
        "            {\"schema\": {\"$ref\": \"#/components/schemas/User\"}}}}",
        "        }",
        "      }",
        "    }",
        "  },",
        "  \"components\": {",
        "    \"schemas\": {",
        "      \"User\": {",
        "        \"type\": \"object\",",
        "        \"required\": [\"name\", \"address\"],",
        "        \"properties\": {",
        "          \"name\": {\"type\": \"string\", \"description\": \"用户名\"},",
        "          \"age\": {\"type\": \"integer\", \"format\": \"int32\"},",
        "          \"score\": {\"type\": \"number\", \"format\": \"double\"},",
        "          \"active\": {\"type\": \"boolean\"},",
        "          \"address\": {\"$ref\": \"#/components/schemas/Address\"},",
        "          \"tags\": {\"type\": \"array\", \"items\": {\"type\": \"string\"}},",
        "          \"roles\": {\"type\": \"array\", \"items\": {\"$ref\": \"#/components/schemas/Role\"}}",
        "        }",
        "      },",
        "      \"Address\": {",
        "        \"type\": \"object\",",
        "        \"required\": [\"city\"],",
        "        \"properties\": {\"city\": {\"type\": \"string\"}, \"zipCode\": {\"type\": \"string\"}}",
        "      },",
        "      \"Role\": {",
        "        \"type\": \"object\",",
        "        \"properties\": {\"id\": {\"type\": \"integer\", \"format\": \"int64\"},",
        "          \"name\": {\"type\": \"string\"}}",
        "      },",
        "      \"UserResponse\": {",
        "        \"type\": \"object\",",
        "        \"properties\": {",
        "          \"code\": {\"type\": \"integer\"},",
        "          \"message\": {\"type\": \"string\"},",
        "          \"data\": {\"$ref\": \"#/components/schemas/User\"}",
        "        }",
        "      }",
        "    }",
        "  }",
        "}");

    List<ServiceApiBO> result = strategy.importContent("service-1", json);

    assertEquals(3, result.size());
    assertEquals(3, repository.saveCalls);
    ServiceApiBO dir = result.stream()
        .filter(api -> Objects.equals(api.getApiType(), ApiType.DIR.getType()))
        .findFirst().orElseThrow(AssertionError::new);
    assertEquals("用户", dir.getApiName());
    assertEquals("service-1", dir.getServiceId());

    ServiceApiBO getApi = findApi(result, "/v1/users/{id}", "GET");
    assertNotNull(getApi);
    assertEquals("查询用户", getApi.getApiName());
    assertEquals("查询用户", getApi.getDescription());
    assertEquals("http", getApi.getType());
    assertEquals(dir.getApiId(), getApi.getParentId());
    assertTrue(getApi.getHeader().containsKey("Authorization"));

    ApiParamModel idParam = findParam(getApi.getRequestParams(), "id");
    assertEquals(Position.Path.name(), idParam.getPosition());
    assertTrue(idParam.isRequired());
    assertEquals(ParamValueType.String.name(), idParam.getType());
    ApiParamModel verboseParam = findParam(getApi.getRequestParams(), "verbose");
    assertEquals(Position.Query.name(), verboseParam.getPosition());
    assertFalse(verboseParam.isRequired());
    assertEquals(ParamValueType.Boolean.name(), verboseParam.getType());
    ApiParamModel headerParam = findParam(getApi.getRequestParams(), "Authorization");
    assertEquals(Position.Header.name(), headerParam.getPosition());
    assertTrue(headerParam.isRequired());

    assertEquals(3, getApi.getResponseParams().size());
    ApiParamModel codeParam = findParam(getApi.getResponseParams(), "code");
    assertEquals(ParamValueType.Integer.name(), codeParam.getType());
    assertNull(codeParam.getPosition());
    ApiParamModel dataParam = findParam(getApi.getResponseParams(), "data");
    assertEquals(ParamValueType.Object.name(), dataParam.getType());
    assertEquals("User", dataParam.getObjectName());
    assertUserParam(dataParam);

    ServiceApiBO postApi = findApi(result, "/v1/users", "POST");
    assertNotNull(postApi);
    assertEquals("createUser", postApi.getApiName());
    assertEquals(7, postApi.getRequestParams().size());
    ApiParamModel nameBody = findParam(postApi.getRequestParams(), "name");
    assertEquals(Position.Body.name(), nameBody.getPosition());
    assertTrue(nameBody.isRequired());
    assertEquals("用户名", nameBody.getDescription());
    ApiParamModel addressBody = findParam(postApi.getRequestParams(), "address");
    assertEquals(Position.Body.name(), addressBody.getPosition());
    assertTrue(addressBody.isRequired());
    assertEquals("Address", addressBody.getObjectName());
    assertEquals("city", addressBody.getChildren().get(0).getParamKey());
    assertTrue(addressBody.getChildren().get(0).isRequired());
    assertEquals(7, postApi.getResponseParams().size());
  }

  @Test
  void shouldImportSwagger2YamlWithDefinitionsFormDataAndCycleRef() {
    String yaml = String.join("\n",
        "swagger: \"2.0\"",
        "info:",
        "  title: Pet Service",
        "basePath: /api",
        "paths:",
        "  /pets/{petId}:",
        "    get:",
        "      tags:",
        "        - pet",
        "      summary: 查询宠物",
        "      parameters:",
        "        - name: petId",
        "          in: path",
        "          required: true",
        "          type: integer",
        "          format: int64",
        "        - name: apiKey",
        "          in: header",
        "          required: true",
        "          type: string",
        "          default: secret-key",
        "      responses:",
        "        \"200\":",
        "          description: ok",
        "          schema:",
        "            $ref: '#/definitions/Pet'",
        "  /pets:",
        "    post:",
        "      tags: [pet]",
        "      summary: 上传宠物",
        "      parameters:",
        "        - name: file",
        "          in: formData",
        "          required: true",
        "          type: file",
        "        - name: name",
        "          in: formData",
        "          type: string",
        "      responses:",
        "        \"200\":",
        "          description: ok",
        "definitions:",
        "  Pet:",
        "    type: object",
        "    required: [id]",
        "    properties:",
        "      id:",
        "        type: integer",
        "        format: int64",
        "      name:",
        "        type: string",
        "      status:",
        "        type: string",
        "        enum: [available, sold]",
        "      owner:",
        "        $ref: '#/definitions/Owner'",
        "  Owner:",
        "    type: object",
        "    properties:",
        "      name:",
        "        type: string",
        "      pets:",
        "        type: array",
        "        items:",
        "          $ref: '#/definitions/Pet'");

    List<ServiceApiBO> result = strategy.importContent("service-2", yaml);

    assertEquals(3, result.size());
    ServiceApiBO dir = result.stream()
        .filter(api -> Objects.equals(api.getApiType(), ApiType.DIR.getType()))
        .findFirst().orElseThrow(AssertionError::new);
    assertEquals("pet", dir.getApiName());

    ServiceApiBO getApi = findApi(result, "/api/pets/{petId}", "GET");
    assertNotNull(getApi);
    assertEquals("查询宠物", getApi.getApiName());
    assertEquals(dir.getApiId(), getApi.getParentId());
    assertEquals("secret-key", getApi.getHeader().get("apiKey"));

    ApiParamModel petIdParam = findParam(getApi.getRequestParams(), "petId");
    assertEquals(Position.Path.name(), petIdParam.getPosition());
    assertEquals(ParamValueType.Long.name(), petIdParam.getType());
    ApiParamModel apiKeyParam = findParam(getApi.getRequestParams(), "apiKey");
    assertEquals(Position.Header.name(), apiKeyParam.getPosition());
    assertTrue(apiKeyParam.isRequired());

    ApiParamModel idParam = findParam(getApi.getResponseParams(), "id");
    assertEquals(ParamValueType.Long.name(), idParam.getType());
    assertTrue(idParam.isRequired());
    ApiParamModel statusParam = findParam(getApi.getResponseParams(), "status");
    assertEquals(ParamValueType.String.name(), statusParam.getType());
    ApiParamModel ownerParam = findParam(getApi.getResponseParams(), "owner");
    assertEquals(ParamValueType.Object.name(), ownerParam.getType());
    assertEquals("Owner", ownerParam.getObjectName());
    ApiParamModel petsParam = findParam(ownerParam.getChildren(), "pets");
    assertEquals(ParamValueType.Array.name(), petsParam.getType());
    assertEquals("List", petsParam.getObjectName());
    assertEquals(1, petsParam.getChildren().size());
    ApiParamModel cycleItem = petsParam.getChildren().get(0);
    assertEquals(ParamValueType.Object.name(), cycleItem.getType());
    assertEquals("Pet", cycleItem.getObjectName());
    assertNull(cycleItem.getChildren(), "循环引用不能继续展开");

    ServiceApiBO postApi = findApi(result, "/api/pets", "POST");
    assertNotNull(postApi);
    assertEquals(2, postApi.getRequestParams().size());
    ApiParamModel fileParam = findParam(postApi.getRequestParams(), "file");
    assertEquals(Position.Body.name(), fileParam.getPosition());
    assertEquals(ParamValueType.String.name(), fileParam.getType());
    assertTrue(fileParam.isRequired());
    ApiParamModel nameParam = findParam(postApi.getRequestParams(), "name");
    assertEquals(Position.Body.name(), nameParam.getPosition());
    assertFalse(nameParam.isRequired());
    assertTrue(postApi.getResponseParams().isEmpty());
  }

  @Test
  void repeatedImportShouldUpdateExistingApiAndKeepGenerateConfig() {
    String json = String.join("\n",
        "{",
        "  \"openapi\": \"3.0.0\",",
        "  \"info\": {\"title\": \"t\"},",
        "  \"paths\": {",
        "    \"/orders\": {",
        "      \"get\": {",
        "        \"tags\": [\"订单\"],",
        "        \"summary\": \"订单列表\",",
        "        \"responses\": {\"200\": {\"description\": \"ok\"}}",
        "      }",
        "    }",
        "  }",
        "}");
    ServiceApiBO existingDir = new ServiceApiBO();
    existingDir.setApiId("old-dir");
    existingDir.setApiName("订单");
    existingDir.setApiType(ApiType.DIR.getType());
    existingDir.setServiceId("service-1");

    ServiceApiBO existingApi = new ServiceApiBO();
    existingApi.setApiId("old-api");
    existingApi.setApiName("old name");
    existingApi.setApiType(ApiType.API.getType());
    existingApi.setServiceId("service-1");
    existingApi.setResource("/orders");
    // 已有接口的方法大小写不一致时也应按同一接口覆盖
    existingApi.setMethod("get");
    existingApi.setClassName("OrderClient");
    existingApi.setClassMethod("listOrders");
    existingApi.setBodyClass("OrderReq");
    existingApi.setResultClass("OrderResp");
    existingApi.setStatus(2);
    repository.existing.addAll(Arrays.asList(existingDir, existingApi));

    List<ServiceApiBO> result = strategy.importContent("service-1", json);

    assertEquals(0, repository.saveCalls);
    assertEquals(2, repository.updateCalls);
    assertEquals(2, result.size());
    ServiceApiBO api = findApi(result, "/orders", "GET");
    assertNotNull(api);
    assertEquals("old-api", api.getApiId());
    assertEquals("订单列表", api.getApiName());
    assertEquals("OrderClient", api.getClassName());
    assertEquals("listOrders", api.getClassMethod());
    assertEquals("OrderReq", api.getBodyClass());
    assertEquals("OrderResp", api.getResultClass());
    assertEquals(2, api.getStatus());
    assertEquals("old-dir", api.getParentId());
  }

  @Test
  void invalidDocumentShouldThrowFormatError() {
    CommonException empty = assertThrows(CommonException.class,
        () -> strategy.importContent("service-1", "   "));
    assertEquals("Service.000021", empty.getCode());
    assertEquals(400, empty.getHttpStatus());

    CommonException noVersion = assertThrows(CommonException.class,
        () -> strategy.importContent("service-1", "{\"paths\":{\"/a\":{}}}"));
    assertEquals("Service.000021", noVersion.getCode());
    assertTrue(noVersion.getMessage().contains("版本"));

    assertThrows(CommonException.class,
        () -> strategy.importContent("service-1", "{\"openapi\":\"3.0.0\",\"paths\":{}}"));
    assertThrows(CommonException.class,
        () -> strategy.importContent("service-1", "{\"openapi\":"));
    assertThrows(CommonException.class,
        () -> strategy.importContent("service-1", "not a valid: [yaml"));
    assertThrows(CommonException.class,
        () -> strategy.importContent("service-1", "[\"array\"]"));
    assertEquals(0, repository.saveCalls);
  }

  @Test
  void shouldFallbackToInfoTitleAndExpandInlineObjectAndServerVariables() {
    String yaml = String.join("\n",
        "openapi: 3.0.3",
        "info:",
        "  title: 订单服务",
        "servers:",
        "  - url: /gateway/{version}",
        "    variables:",
        "      version:",
        "        default: v2",
        "paths:",
        "  /orders:",
        "    post:",
        "      requestBody:",
        "        required: true",
        "        content:",
        "          application/json:",
        "            schema:",
        "              type: object",
        "              required: [items, address]",
        "              properties:",
        "                items:",
        "                  type: array",
        "                  items:",
        "                    type: object",
        "                    properties:",
        "                      sku:",
        "                        type: string",
        "                address:",
        "                  type: object",
        "                  properties:",
        "                    province:",
        "                      type: string",
        "      responses:",
        "        default:",
        "          description: ok",
        "          content:",
        "            application/json:",
        "              schema:",
        "                type: object",
        "                properties:",
        "                  orderId:",
        "                    type: string");

    List<ServiceApiBO> result = strategy.importContent("service-3", yaml);

    assertEquals(2, result.size());
    ServiceApiBO dir = result.stream()
        .filter(api -> Objects.equals(api.getApiType(), ApiType.DIR.getType()))
        .findFirst().orElseThrow(AssertionError::new);
    assertEquals("订单服务", dir.getApiName());

    ServiceApiBO api = findApi(result, "/gateway/v2/orders", "POST");
    assertNotNull(api);
    assertEquals("POST /orders", api.getApiName());
    assertEquals("POST /orders", api.getDescription());

    ApiParamModel itemsParam = findParam(api.getRequestParams(), "items");
    assertEquals(ParamValueType.Array.name(), itemsParam.getType());
    assertEquals("List", itemsParam.getObjectName());
    assertTrue(itemsParam.isRequired());
    assertEquals(1, itemsParam.getChildren().size());
    ApiParamModel itemObject = itemsParam.getChildren().get(0);
    assertEquals(ParamValueType.Object.name(), itemObject.getType());
    assertEquals("ItemsItem", itemObject.getObjectName());
    assertEquals("sku", itemObject.getChildren().get(0).getParamKey());
    ApiParamModel addressParam = findParam(api.getRequestParams(), "address");
    assertEquals(ParamValueType.Object.name(), addressParam.getType());
    assertEquals("Address", addressParam.getObjectName());
    assertTrue(addressParam.isRequired());
    assertEquals("province", addressParam.getChildren().get(0).getParamKey());

    assertEquals(1, api.getResponseParams().size());
    ApiParamModel orderIdParam = api.getResponseParams().get(0);
    assertEquals("orderId", orderIdParam.getParamKey());
    assertEquals(ParamValueType.String.name(), orderIdParam.getType());
    assertNull(orderIdParam.getPosition());
  }

  @Test
  void shouldHandleUnionMapSanitizeAndArrayResponse() {
    String json = String.join("\n",
        "{",
        "  \"openapi\": \"3.0.1\",",
        "  \"info\": {\"title\": \"t\"},",
        "  \"paths\": {",
        "    \"/things\": {",
        "      \"get\": {",
        "        \"tags\": [\"thing\"],",
        "        \"summary\": \"列表\",",
        "        \"responses\": {",
        "          \"200\": {\"description\": \"ok\", \"content\": {\"application/json\":",
        "            {\"schema\": {\"type\": \"array\", \"items\": {\"$ref\": \"#/components/schemas/Thing\"}}}}}",
        "        }",
        "      },",
        "      \"post\": {",
        "        \"tags\": [\"thing\"],",
        "        \"summary\": \"创建\",",
        "        \"requestBody\": {\"content\": {\"application/json\": {\"schema\": {",
        "          \"type\": \"object\",",
        "          \"properties\": {",
        "            \"class\": {\"type\": \"string\"},",
        "            \"user-name\": {\"type\": \"string\"},",
        "            \"big\": {\"type\": \"integer\", \"format\": \"int64\"},",
        "            \"ratio\": {\"type\": \"number\", \"format\": \"float\"},",
        "            \"amount\": {\"type\": \"number\"},",
        "            \"metadata\": {\"type\": \"object\", \"additionalProperties\": {\"type\": \"string\"}},",
        "            \"payload\": {\"anyOf\": [{\"$ref\": \"#/components/schemas/Thing\"},",
        "              {\"type\": \"null\"}]}",
        "          }",
        "        }}}},",
        "        \"responses\": {\"200\": {\"description\": \"ok\"}}",
        "      }",
        "    }",
        "  },",
        "  \"components\": {\"schemas\": {\"Thing\": {\"type\": \"object\",",
        "    \"properties\": {\"id\": {\"type\": \"string\"},",
        "      \"child\": {\"$ref\": \"#/components/schemas/Thing\"}}",
        "  }}}",
        "}");

    List<ServiceApiBO> result = strategy.importContent("service-4", json);

    ServiceApiBO getApi = findApi(result, "/things", "GET");
    assertNotNull(getApi);
    assertEquals(1, getApi.getResponseParams().size());
    ApiParamModel dataParam = getApi.getResponseParams().get(0);
    assertEquals("data", dataParam.getParamKey());
    assertEquals(ParamValueType.Array.name(), dataParam.getType());
    assertEquals("List", dataParam.getObjectName());
    assertEquals(1, dataParam.getChildren().size());
    ApiParamModel thingItem = dataParam.getChildren().get(0);
    assertEquals(ParamValueType.Object.name(), thingItem.getType());
    assertEquals("Thing", thingItem.getObjectName());
    assertEquals(2, thingItem.getChildren().size());
    ApiParamModel childParam = findParam(thingItem.getChildren(), "child");
    assertEquals(ParamValueType.Object.name(), childParam.getType());
    assertEquals("Thing", childParam.getObjectName());
    assertNull(childParam.getChildren());

    ServiceApiBO postApi = findApi(result, "/things", "POST");
    assertNotNull(postApi);
    ApiParamModel keywordParam = findParam(postApi.getRequestParams(), "_class_");
    assertNotNull(keywordParam);
    assertTrue(postApi.getRequestParams().stream().noneMatch(p -> "class".equals(p.getParamKey())));
    assertNotNull(findParam(postApi.getRequestParams(), "user_name"));
    assertEquals(ParamValueType.Long.name(), findParam(postApi.getRequestParams(), "big").getType());
    assertEquals(ParamValueType.Float.name(), findParam(postApi.getRequestParams(), "ratio").getType());
    assertEquals(ParamValueType.Double.name(), findParam(postApi.getRequestParams(), "amount").getType());
    ApiParamModel metadataParam = findParam(postApi.getRequestParams(), "metadata");
    assertEquals(ParamValueType.Map.name(), metadataParam.getType());
    assertEquals(ParamValueType.Map.name(), metadataParam.getObjectName());
    ApiParamModel payloadParam = findParam(postApi.getRequestParams(), "payload");
    assertEquals(ParamValueType.Object.name(), payloadParam.getType());
    assertEquals("Thing", payloadParam.getObjectName());
    assertEquals(2, payloadParam.getChildren().size());
  }

  private void assertUserParam(ApiParamModel userParam) {
    ApiParamModel nameParam = findParam(userParam.getChildren(), "name");
    assertEquals(ParamValueType.String.name(), nameParam.getType());
    assertTrue(nameParam.isRequired());
    assertEquals("用户名", nameParam.getDescription());
    ApiParamModel ageParam = findParam(userParam.getChildren(), "age");
    assertEquals(ParamValueType.Integer.name(), ageParam.getType());
    assertEquals(ParamValueType.Double.name(),
        findParam(userParam.getChildren(), "score").getType());
    ApiParamModel addressParam = findParam(userParam.getChildren(), "address");
    assertEquals(ParamValueType.Object.name(), addressParam.getType());
    assertEquals("Address", addressParam.getObjectName());
    ApiParamModel cityParam = findParam(addressParam.getChildren(), "city");
    assertTrue(cityParam.isRequired());
    ApiParamModel tagsParam = findParam(userParam.getChildren(), "tags");
    assertEquals(ParamValueType.Array.name(), tagsParam.getType());
    assertEquals("List", tagsParam.getObjectName());
    assertNull(tagsParam.getChildren());
    ApiParamModel rolesParam = findParam(userParam.getChildren(), "roles");
    assertEquals(ParamValueType.Array.name(), rolesParam.getType());
    assertEquals(1, rolesParam.getChildren().size());
    ApiParamModel roleItem = rolesParam.getChildren().get(0);
    assertEquals(ParamValueType.Object.name(), roleItem.getType());
    assertEquals("Role", roleItem.getObjectName());
    assertEquals(ParamValueType.Long.name(), findParam(roleItem.getChildren(), "id").getType());
  }

  private ServiceApiBO findApi(List<ServiceApiBO> result, String resource, String method) {
    return result.stream()
        .filter(ServiceApiBO::isApi)
        .filter(api -> resource.equals(api.getResource()) && method.equals(api.getMethod()))
        .findFirst().orElse(null);
  }

  private ApiParamModel findParam(List<ApiParamModel> params, String paramKey) {
    if (params == null) {
      return null;
    }
    return params.stream().filter(param -> paramKey.equals(param.getParamKey()))
        .findFirst().orElse(null);
  }

  private static class StubServiceApiRepository implements IServiceApiCommandRepository {

    private final List<ServiceApiBO> existing = new ArrayList<>();
    private final List<ServiceApiBO> saved = new ArrayList<>();
    private final List<ServiceApiBO> updated = new ArrayList<>();
    private int saveCalls;
    private int updateCalls;

    @Override
    public boolean saveApi(ServiceApiBO serviceApi) {
      saveCalls++;
      saved.add(serviceApi);
      return true;
    }

    @Override
    public boolean saveBatch(List<ServiceApiBO> serviceApis) {
      saved.addAll(serviceApis);
      return true;
    }

    @Override
    public boolean updateApi(ServiceApiBO serviceApi) {
      updateCalls++;
      updated.add(serviceApi);
      return true;
    }

    @Override
    public boolean deleteApi(String apiId) {
      return true;
    }

    @Override
    public boolean batchDeleteApi(List<String> apiIds) {
      return true;
    }

    @Override
    public ServiceApiBO getServiceApi(String apiId) {
      return existing.stream().filter(api -> apiId.equals(api.getApiId()))
          .findFirst().orElse(null);
    }

    @Override
    public List<ServiceApiBO> getApiByService(String serviceId) {
      return new ArrayList<>(existing);
    }

    @Override
    public List<ServiceApiBO> getServiceApiList(List<String> apiIds) {
      List<ServiceApiBO> result = new ArrayList<>();
      for (ServiceApiBO api : existing) {
        if (apiIds.contains(api.getApiId())) {
          result.add(api);
        }
      }
      return result;
    }
  }
}
