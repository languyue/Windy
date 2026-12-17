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
}
