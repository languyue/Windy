package com.zj.starter.handler;

import com.zj.common.digest.DigestAccess;
import com.zj.contract.support.exception.CommonException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.ResponseMeta;
import java.util.List;
import javax.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * console 进程的全局异常处理，@ControllerAdvice 只属于 Web 进程，不放在公共模块。
 *
 * @author guyuelan
 * @since 2021/9/28
 */
@Slf4j
@ControllerAdvice
public class GlobalExceptionHandler {

  public static final String LEFT_STRING = "【";
  public static final String RIGHT_STRING = "】 ";

  @ResponseBody
  @ExceptionHandler(Exception.class)
  public ResponseEntity<ResponseMeta> handleException(Exception e, HttpServletRequest request) {
    // 带出请求方法与 URI, 否则仅凭堆栈无法定位是哪个接口报错
    log.error("get error method={} uri={} query={}", request.getMethod(), request.getRequestURI(),
        request.getQueryString(), e);
    DigestAccess.markFailure(ErrorCode.ERROR.getCode(), e.getMessage());
    return new ResponseEntity<>(new ResponseMeta(ErrorCode.ERROR.getCode(), ErrorCode.ERROR.getMessage(), null),
        HttpStatus.INTERNAL_SERVER_ERROR);
  }

  @ResponseBody
  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ResponseMeta> handleParamValidateException(MethodArgumentNotValidException e) {
    log.warn("param validate error", e);
    String message = resetParamErrorMsg(e);
    DigestAccess.markReject(ErrorCode.PARAM_VALIDATE_ERROR.getCode(), message);
    return new ResponseEntity<>(new ResponseMeta(ErrorCode.PARAM_VALIDATE_ERROR.getCode(),
        message, null), HttpStatus.valueOf(ErrorCode.PARAM_VALIDATE_ERROR.getHttpStatus()));
  }

  private String resetParamErrorMsg(Exception e) {
    List<FieldError> errors = ((MethodArgumentNotValidException) e)
        .getBindingResult().getFieldErrors();
    StringBuilder stringBuilder = new StringBuilder();
    errors.forEach(fieldError -> stringBuilder.append(LEFT_STRING).append(fieldError.getField()).append(RIGHT_STRING)
        .append(fieldError.getDefaultMessage()));
    return stringBuilder.toString();
  }

  @ResponseBody
  @ExceptionHandler(CommonException.class)
  public ResponseEntity<ResponseMeta> handleBusinessException(CommonException commonException) {
    log.warn("common error", commonException);
    if (commonException.getHttpStatus() >= 500) {
      DigestAccess.markFailure(commonException.getCode(), commonException.getMessage());
    } else {
      DigestAccess.markReject(commonException.getCode(), commonException.getMessage());
    }
    return new ResponseEntity<>(new ResponseMeta(commonException.getCode(), commonException.getMessage()),
        HttpStatus.valueOf(commonException.getHttpStatus()));
  }
}
