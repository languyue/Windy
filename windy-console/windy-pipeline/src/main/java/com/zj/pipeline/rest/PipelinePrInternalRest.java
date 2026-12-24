package com.zj.pipeline.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditIgnore;
import com.zj.common.audit.AuditOperation;
import com.zj.contract.model.pr.PrNodeRequest;
import com.zj.contract.model.pr.PrNodeSyncResult;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.pipeline.service.PrService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * master执行PR审核/合并节点时的内部调用入口。
 *
 * @author guyuelan
 */
@RestController
@RequestMapping("/v1/devops/pipeline/pr/internal")
@AuditOperation(category = AuditCategory.PIPELINE, action = "pipeline.pr.internal", targetType = "PIPELINE_PR")
public class PipelinePrInternalRest {

  private final PrService prService;

  public PipelinePrInternalRest(PrService prService) {
    this.prService = prService;
  }

  @PostMapping("/review/sync")
  @AuditIgnore
  public ResponseMeta<PrNodeSyncResult> syncPrReview(@RequestBody PrNodeRequest request) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, prService.syncPrReview(request));
  }

  @PostMapping("/merge")
  @AuditIgnore
  public ResponseMeta<PrNodeSyncResult> mergePr(@RequestBody PrNodeRequest request) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, prService.mergePr(request));
  }
}
