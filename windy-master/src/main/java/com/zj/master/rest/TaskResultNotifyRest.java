package com.zj.master.rest;

import com.zj.common.digest.DigestEvent;
import com.zj.common.digest.Module;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.master.service.ClientNotifyService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author guyuelan
 * @since 2023/5/16
 */
@RestController
@RequestMapping("/v1/devops/dispatch")
public class TaskResultNotifyRest {

  private final ClientNotifyService clientNotifyService;

  public TaskResultNotifyRest(ClientNotifyService clientNotifyService) {
    this.clientNotifyService = clientNotifyService;
  }

  @PostMapping("/notify")
  @DigestEvent(module = Module.SYSTEM, event = "system.notify.receive")
  public ResponseMeta<Boolean> notifyEvent(@RequestBody TaskExecutionNotifyEvent resultEvent) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, clientNotifyService.notifyEvent(resultEvent));
  }

}
