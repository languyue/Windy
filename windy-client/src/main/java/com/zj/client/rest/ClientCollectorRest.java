package com.zj.client.rest;

import com.zj.contract.model.service.ToolLoadResult;
import com.zj.contract.model.service.ToolVersionDto;
import com.zj.client.service.ClientCollector;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.ClientCollectDto;
import com.zj.contract.model.rpc.ResponseMeta;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author guyuelan
 * @since 2023/7/4
 */
@RestController
@RequestMapping("/v1/devops/client")
public class ClientCollectorRest {

  private final ClientCollector clientCollector;

  public ClientCollectorRest(ClientCollector clientCollector) {
    this.clientCollector = clientCollector;
  }

  @GetMapping("/instance")
  public ResponseMeta<ClientCollectDto> getInstance() {
    return new ResponseMeta<>(ErrorCode.SUCCESS, clientCollector.getInstanceInfo());
  }

  @PostMapping("/load/build/version")
  public ResponseMeta<ToolLoadResult> loadToolVersion(@RequestBody ToolVersionDto toolVersionDto) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, clientCollector.loadLocalToolVersion(toolVersionDto));
  }

}
