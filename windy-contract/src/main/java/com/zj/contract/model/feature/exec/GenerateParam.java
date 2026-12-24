package com.zj.contract.model.feature.exec;


import com.zj.contract.model.pipeline.node.BaseDispatch;
import com.zj.contract.model.service.ApiModel;
import java.util.List;
import lombok.Data;

@Data
public class GenerateParam extends BaseDispatch {
  /**
   * 服务名称
   * */
  private String service;

  /**
   * 服务Id
   * */
  private String serviceId;

  /**
   * 打包的包名路径
   * */
  private String packageName;

  /**
   * maven打包的版本
   * */
  private String version;

  /**
   * jar包groupId
   * */
  private String groupId;

  /**
   * jar包artifactId
   * */
  private String artifactId;

  /**
   * 版本描述
   */
  private String description;

  /**
   * 访问maven的用户
   * */
  private String mavenUser;

  /**
   * 访问maven的密码
   * */
  private String mavenPwd;

  /**
   * 访问的maven仓库地址(settings中配置的地址)
   * */
  private String mavenRepository;

  /**
   * 服务列表
   */
  private List<ApiModel> apiList;

  /**
   * 构建工具路径
   */
  private String buildPath;

  /**
   * 调度日志Id，master 下发时携带，用于回写调度日志终态
   */
  private String logId;
}
