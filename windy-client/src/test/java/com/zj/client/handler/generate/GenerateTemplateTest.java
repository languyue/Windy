package com.zj.client.handler.generate;

import com.zj.client.entity.bo.ApiItem;
import com.zj.client.entity.bo.ApiItem.MethodParam;
import com.zj.client.entity.bo.FreemarkerContext;
import com.zj.client.utils.FreemarkerUtils;
import freemarker.template.Template;
import org.junit.jupiter.api.Test;

import java.io.StringWriter;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 代码生成模板渲染：参数分隔、Header 注解、Body 参数以及无实体时的 import 都必须正确，
 * 否则生成的代码无法通过 javac 编译。
 *
 * @author guyuelan
 */
public class GenerateTemplateTest {

  @Test
  void controllerAndServiceShouldRenderPathQueryHeaderAndBody() throws Exception {
    FreemarkerContext context = new FreemarkerContext();
    context.setPackageName("com.zj.demo");
    context.setClassName("Demo");
    context.setImportModel(true);

    ApiItem apiItem = new ApiItem();
    apiItem.setUri("/users/{id}");
    apiItem.setHttpMethod("POST");
    apiItem.setResultClass("ResponseModel");
    apiItem.setMethodName("create");
    apiItem.setBodyClass("User");
    apiItem.setLowerBodyClass("user");
    apiItem.setParams(Arrays.asList(
        param("Path", "id", "String", "true"),
        param("Query", "name", "String", "true"),
        param("Header", "token", "String", "false")));
    context.setParamList(Collections.singletonList(apiItem));

    String controller = render("Controller.ftl", context);
    String service = render("Service.ftl", context);

    assertTrue(controller.contains("@PathVariable(value = \"id\") String id"));
    assertTrue(controller.contains("@RequestParam(value = \"name\") String name"));
    assertTrue(controller.contains("@RequestHeader(value = \"token\", required = false) String token"));
    assertTrue(controller.contains(
        "@RequestBody User user)"), "body 参数应该以逗号衔接在其它参数之后");
    assertTrue(controller.contains("RequestMethod.POST"));
    assertTrue(controller.contains("return DemoService.create(id, name, token, user);"));
    assertTrue(controller.contains("import com.zj.demo.model.*;"));
    assertTrue(service.contains("ResponseModel create(String id, String name, String token, User user);"));
  }

  @Test
  void templateWithoutEntityShouldNotImportModelPackage() throws Exception {
    FreemarkerContext context = new FreemarkerContext();
    context.setPackageName("com.zj.demo");
    context.setClassName("Demo");
    context.setImportModel(false);

    ApiItem apiItem = new ApiItem();
    apiItem.setUri("/hello");
    apiItem.setHttpMethod("GET");
    apiItem.setResultClass("String");
    apiItem.setMethodName("hello");
    apiItem.setBodyClass("");
    apiItem.setLowerBodyClass("");
    apiItem.setParams(Collections.emptyList());
    context.setParamList(Collections.singletonList(apiItem));

    String controller = render("Controller.ftl", context);
    String service = render("Service.ftl", context);

    assertFalse(controller.contains(".model.*;"));
    assertFalse(service.contains(".model.*;"));
    assertTrue(controller.contains("public String hello()"));
    assertTrue(controller.contains("return DemoService.hello();"));
    assertTrue(service.contains("String hello();"));
  }

  private static MethodParam param(String position, String name, String type, String required) {
    MethodParam methodParam = new MethodParam();
    methodParam.setPosition(position);
    methodParam.setName(name);
    methodParam.setType(type);
    methodParam.setRequired(required);
    return methodParam;
  }

  private static String render(String templateName, FreemarkerContext context) throws Exception {
    Template template = FreemarkerUtils.getInstance().getTemplate(templateName);
    StringWriter writer = new StringWriter();
    template.process(context, writer);
    return writer.toString();
  }
}
