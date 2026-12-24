package com.zj.master.entity.vo;

import com.zj.contract.model.pipeline.ConfigDetail;
import com.zj.domain.entity.bo.pipeline.PipelineActionBO;
import lombok.Data;

import java.util.Map;

/**
 * @author guyuelan
 * @since 2023/5/9
 */
@Data
public class ActionDetail {

  private ConfigDetail configDetail;

  private PipelineActionBO action;

  /**
   * 调用环境变量（敏感变量已解密），仅 v2 定义有值
   */
  private Map<String, String> envValues;

  /**
   * oauth2 鉴权预先换取到的 access_token
   */
  private String oauthToken;

  public ActionDetail(ConfigDetail configDetail, PipelineActionBO action) {
    this.configDetail = configDetail;
    this.action = action;
  }

  public ActionDetail(ConfigDetail configDetail, PipelineActionBO action,
      Map<String, String> envValues, String oauthToken) {
    this.configDetail = configDetail;
    this.action = action;
    this.envValues = envValues;
    this.oauthToken = oauthToken;
  }
}
