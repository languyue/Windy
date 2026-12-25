package com.zj.client.entity.bo;

import com.zj.client.entity.bo.EntityItem.PropertyItem;
import java.util.List;
import lombok.Data;

@Data
public class FreemarkerContext {

  private String packageName;

  private String className;

  private List<ApiItem> paramList;

  private List<PropertyItem> properties;

  /**
   * 本次是否生成了 model 包下的实体类，没有实体时不能写 model 通配 import，否则 javac 报包不存在
   */
  private Boolean importModel;
}
