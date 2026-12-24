package com.zj.pipeline.git.hook;

/**
 * 归一化后的PR事件动作。
 *
 * @author guyuelan
 */
public enum GitPrAction {
  OPENED,
  REOPENED,
  UPDATED,
  SYNCHRONIZED,
  CLOSED,
  MERGED,
  REVIEW_SUBMITTED,
  REVIEW_DISMISSED,
  UNKNOWN
}
