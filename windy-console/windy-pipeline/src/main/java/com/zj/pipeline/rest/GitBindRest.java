package com.zj.pipeline.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditIgnore;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;

import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.interaction.git.CommitMessage;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.domain.entity.bo.pipeline.BindBranchBO;
import com.zj.pipeline.service.GitBindService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * @author guyuelan
 * @since 2021/10/15
 */

@Slf4j
@RequestMapping("/v1/devops/pipeline")
@RestController
@AuditOperation(category = AuditCategory.PIPELINE, action = "pipeline.git-bind", targetType = "GIT_BIND")
public class GitBindRest {

  private final GitBindService gitBindService;

  public GitBindRest(GitBindService gitBindService) {
    this.gitBindService = gitBindService;
  }

  @ResponseBody
  @GetMapping("/services/{serviceId}/{branchName}/commits")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<List<CommitMessage>> getBranchCommits(@PathVariable("branchName") String branchName,
                                                            @PathVariable("serviceId") String serviceId) {
    return new ResponseMeta<List<CommitMessage>>(ErrorCode.SUCCESS, gitBindService.getBranchCommits(serviceId, branchName));
  }
  @ResponseBody
  @PostMapping("/git/bind")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  public ResponseMeta<String> createGitBind(@Validated @RequestBody BindBranchBO bindBranchBO) {
    return new ResponseMeta<String>(ErrorCode.SUCCESS, gitBindService.createGitBind(bindBranchBO));
  }

  @ResponseBody
  @GetMapping("/{pipelineId}/git/binds")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<List<BindBranchBO>> listGitBinds(
      @PathVariable("pipelineId") String pipelineId) {
    return new ResponseMeta<List<BindBranchBO>>(ErrorCode.SUCCESS, gitBindService.listGitBinds(pipelineId));
  }

  @ResponseBody
  @PutMapping("/git/bind")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  public ResponseMeta<Boolean> updatePipeline(@RequestBody BindBranchBO bindBranchBO) {
    return new ResponseMeta<Boolean>(ErrorCode.SUCCESS, gitBindService.updateGitBind(bindBranchBO));
  }

  @ResponseBody
  @DeleteMapping("/{pipelineId}/git/bind/{bindId}")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  @AuditOperation(category = AuditCategory.PIPELINE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
  public ResponseMeta<Boolean> deletePipeline(@PathVariable("bindId") String bindId,
      @PathVariable("pipelineId") String pipelineId) {
    return new ResponseMeta<Boolean>(ErrorCode.SUCCESS, gitBindService.deleteGitBind(pipelineId,bindId));
  }

  @GetMapping("/{serviceId}/branches")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<List<String>> getServiceBranch(@PathVariable("serviceId") String serviceId) {
    return new ResponseMeta<List<String>>(ErrorCode.SUCCESS, gitBindService.getServiceBranch(serviceId));
  }

  @PostMapping("/web/hook")
  @AuditIgnore
  public ResponseMeta<Boolean> codeWebHook(@RequestParam("platform") String platform, HttpServletRequest request) {
    return new ResponseMeta(ErrorCode.SUCCESS, gitBindService.notifyHook(platform, request));
  }
}
