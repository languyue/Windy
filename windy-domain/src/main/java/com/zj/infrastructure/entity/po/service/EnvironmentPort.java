package com.zj.infrastructure.entity.po.service;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("environment_port")
public class EnvironmentPort {

  private Long id;

  /**
   * 环境Id
   */
  private String envId;

  /**
   * 服务Id
   */
  private String serviceId;

  /**
   * 分配端口
   */
  private Integer port;

  /**
   * 创建时间
   */
  private Long createTime;

  /**
   * 修改时间
   */
  private Long updateTime;
}
