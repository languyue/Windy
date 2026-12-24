package ${packageName}.rest;

<#if importModel!false>import ${packageName}.model.*;
</#if>import ${packageName}.service.*;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;


@RestController
public class ${className}Rest {

  private final I${className}Service ${className}Service;

  public ${className}Rest(I${className}Service ${className}Service){
    this.${className}Service = ${className}Service;
  }

<#list paramList as item>
  @RequestMapping(value = "${item.uri}", method = RequestMethod.${item.httpMethod})
  public ${item.resultClass} ${item.methodName}(<#list item.params as param><#if param.position == "Path">@PathVariable(value = "${param.name}"<#if param.required == "false">, required = false</#if>) ${param.type} ${param.name}</#if><#if param.position == "Query">@RequestParam(value = "${param.name}"<#if param.required == "false">, required = false</#if>) ${param.type} ${param.name}</#if><#if param.position == "Header">@RequestHeader(value = "${param.name}"<#if param.required == "false">, required = false</#if>) ${param.type} ${param.name}</#if><#sep>, </#sep></#list><#if item.bodyClass?? && item.bodyClass != ""><#if item.params?? && item.params?has_content>, </#if>@RequestBody ${item.bodyClass} ${item.lowerBodyClass}</#if>) {
    return ${className}Service.${item.methodName}(<#list item.params as param>${param.name}<#sep>, </#list><#if item.bodyClass?? && item.bodyClass != ""><#if item.params?? && item.params?has_content>, </#if>${item.lowerBodyClass}</#if>);
  }

</#list>
}
