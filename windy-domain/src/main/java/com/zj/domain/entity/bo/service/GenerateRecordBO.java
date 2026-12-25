package com.zj.domain.entity.bo.service;

import com.zj.contract.model.generate.GenerateDetail;
import lombok.Data;

import java.util.List;

@Data
public class GenerateRecordBO {

  private String recordId;

  /**
   * 服务Id
   * */
  private String serviceId;

  /**
   * 执行参数
   * */
  private GenerateDetail generateParams;

  /**
   * 执行结果记录
   * */
  private List<String> generateResult;

  /**
   * 构建的版本号
   */
  private String version;

  /**
   * 版本描述
   */
  private String description;

  /**
   * 执行状态
   * */
  private Integer status;


  private Long createTime;

  private Long updateTime;
}
