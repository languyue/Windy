package com.zj.common.digest;

/**
 * 操作人解析扩展点：各进程从自己的登录上下文（如 Spring Security）填充 actor。
 *
 * @author guyuelan
 */
public interface DigestActorProvider {

  void fill(DigestContext context);
}
