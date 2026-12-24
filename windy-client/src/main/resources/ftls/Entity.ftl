package ${packageName}.model;

import java.io.Serializable;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ${className} implements Serializable {

<#list properties as item>
  private ${item.type} ${item.name};

</#list>
<#list properties as item>
  public void set${item.nameUpper}(${item.type} ${item.name}){
    this.${item.name}=${item.name};
  }

  public ${item.type} get${item.nameUpper}(){
    return this.${item.name};
  }
</#list>
}
