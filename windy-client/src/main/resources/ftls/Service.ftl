package ${packageName}.service;

<#if importModel!false>import ${packageName}.model.*;
</#if>import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

public interface I${className}Service {

<#list paramList as item>
    ${item.resultClass} ${item.methodName}(<#list item.params as param>${param.type} ${param.name}<#sep>, </#list><#if item.bodyClass?? && item.bodyClass != ""><#if item.params?? && item.params?has_content>, </#if>${item.bodyClass} ${item.lowerBodyClass}</#if>);

</#list>
}
