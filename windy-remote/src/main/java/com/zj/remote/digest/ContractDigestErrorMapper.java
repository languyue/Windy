package com.zj.remote.digest;

import com.zj.common.digest.DigestErrorMapper;
import com.zj.common.digest.DigestFailure;
import com.zj.common.digest.Outcome;
import com.zj.contract.support.exception.CommonException;
import com.zj.contract.support.exception.ErrorCode;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * 契约层业务异常到摘要错误信息的映射：CommonException 按 httpStatus 区分 reject/failure，
 * 参数绑定类异常统一映射为 PARAM_VALIDATE_ERROR + reject。
 *
 * @author guyuelan
 */
public class ContractDigestErrorMapper implements DigestErrorMapper {

  @Override
  public DigestFailure map(Throwable throwable) {
    if (throwable == null) {
      return null;
    }
    if (throwable instanceof CommonException) {
      CommonException commonException = (CommonException) throwable;
      Outcome outcome = commonException.getHttpStatus() >= 500 ? Outcome.FAILURE : Outcome.REJECT;
      String code = commonException.getCode();
      String message = commonException.getMessage();
      return new DigestFailure(code, message, outcome);
    }
    if (throwable instanceof MethodArgumentNotValidException
        || throwable instanceof BindException
        || throwable instanceof HttpMessageNotReadableException
        || throwable instanceof MissingServletRequestParameterException
        || throwable instanceof MethodArgumentTypeMismatchException) {
      String message = throwable.getMessage();
      if (message == null || message.trim().isEmpty()) {
        message = ErrorCode.PARAM_VALIDATE_ERROR.getMessage();
      }
      return new DigestFailure(ErrorCode.PARAM_VALIDATE_ERROR.getCode(), message, Outcome.REJECT);
    }
    return null;
  }
}
