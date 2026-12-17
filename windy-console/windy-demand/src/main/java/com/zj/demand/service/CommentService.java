package com.zj.demand.service;

import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.interaction.auth.UserDetail;
import com.zj.common.id.UniqueIdService;
import com.zj.common.utils.OrikaUtil;
import com.zj.demand.entity.CommentDto;
import com.zj.domain.entity.bo.demand.CommentBO;
import com.zj.domain.repository.demand.ICommentCommandRepository;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * @author guyuelan
 * @since 2023/4/17
 */
@Service
public class CommentService {

  private final ICommentCommandRepository commentRepository;
  private final UniqueIdService uniqueIdService;
  private final IAuthService authService;

  public CommentService(ICommentCommandRepository commentRepository, UniqueIdService uniqueIdService, IAuthService authService) {
    this.commentRepository = commentRepository;
    this.uniqueIdService = uniqueIdService;
    this.authService = authService;
  }

  public List<CommentBO> getRelativeComments(String relativeId) {
    return commentRepository.getRelativeComments(relativeId);
  }

  public boolean addComment(CommentDto commentDto) {
    CommentBO commentBO = OrikaUtil.convert(commentDto, CommentBO.class);
    commentBO.setCommentId(uniqueIdService.getUniqueId());
    commentBO.setUserId(authService.getCurrentUserId());
    UserDetail userDetail = authService.getUserDetail();
    String name = Optional.ofNullable(userDetail.getNickName()).filter(StringUtils::isNoneBlank)
            .orElseGet(userDetail::getUserName);
    commentBO.setUserName(name);
    return commentRepository.saveComment(commentBO);
  }

  public Boolean updateComment(CommentDto commentDto) {
    return commentRepository.updateComment(OrikaUtil.convert(commentDto, CommentBO.class));
  }

  public Boolean deleteComment(String commentId) {
    return commentRepository.deleteComment(commentId);
  }
}
