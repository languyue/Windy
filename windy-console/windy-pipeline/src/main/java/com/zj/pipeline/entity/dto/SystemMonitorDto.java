package com.zj.pipeline.entity.dto;

import com.zj.contract.model.rpc.ClientCollectDto;
import com.zj.contract.model.rpc.MasterCollectDto;
import lombok.Data;

import java.util.List;

/**
 * @author guyuelan
 * @since 2023/7/4
 */
@Data
public class SystemMonitorDto {

  private List<ClientCollectDto> clients;

  private List<MasterCollectDto> masters;

  /**
   * 本次监控聚合完成的时间戳（毫秒），用于判断数据新鲜度
   */
  private Long collectedEpochMs;
}
