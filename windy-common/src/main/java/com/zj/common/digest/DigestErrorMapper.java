package com.zj.common.digest;

/**
 * 将业务异常映射为摘要日志错误信息；无法识别时返回 null，交由下一个 mapper 或兜底逻辑。
 *
 * @author guyuelan
 */
public interface DigestErrorMapper {

  DigestFailure map(Throwable throwable);
}
