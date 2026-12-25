package com.zj.demand.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;


import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.support.exception.ErrorCode;
import java.util.List;

import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.demand.entity.CommentDto;
import com.zj.demand.service.CommentService;
import com.zj.domain.entity.bo.demand.CommentBO;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author guyuelan
 * @since 2023/4/17
 */
@RestController
@RequestMapping("/v1/devops")
@AuditOperation(category = AuditCategory.WORKITEM, action = "workitem.comment", targetType = "COMMENT")
public class CommentRest {

  private final CommentService commentService;

  public CommentRest(CommentService commentService) {
    this.commentService = commentService;
  }

  @GetMapping("/{relativeId}/comments")
  @RequiresPermission(PermissionPoint.DEMAND_READ)
  public ResponseMeta<List<CommentBO>>  getComments(@PathVariable("relativeId") String relativeId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        commentService.getRelativeComments(relativeId));
  }

  @PostMapping("/comments")
  @RequiresPermission(PermissionPoint.DEMAND_WRITE)
  public ResponseMeta<Boolean> createComment(@Validated @RequestBody CommentDto commentDto) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, commentService.addComment(commentDto));
  }

  @PutMapping("/comments")
  @RequiresPermission(PermissionPoint.DEMAND_WRITE)
  public ResponseMeta<Boolean> updateComment(@Validated @RequestBody CommentDto commentDto) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, commentService.updateComment(commentDto));
  }

  @DeleteMapping("/{commentId}/comment")
  @RequiresPermission(PermissionPoint.DEMAND_WRITE)
  @AuditOperation(category = AuditCategory.WORKITEM, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
  public ResponseMeta<Boolean> deleteComment(@PathVariable("commentId") String commentId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, commentService.deleteComment(commentId));
  }
}
