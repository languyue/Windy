package com.zj.starter.handler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.zj.common.digest.AccessSpec;
import com.zj.common.digest.DigestAccess;
import com.zj.common.digest.DigestContext;
import com.zj.common.digest.DigestContextHolder;
import com.zj.common.digest.DigestSettings;
import com.zj.common.digest.Module;
import com.zj.common.digest.Outcome;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.CommonException;
import java.util.Arrays;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

/**
 * 全局异常处理测试：锁定统一响应体状态码与文案、参数校验错误信息拼接格式，
 * 以及摘要日志按业务异常状态区分拒绝与失败标记。
 *
 * @author guyuelan
 */
public class GlobalExceptionHandlerTest {

  private GlobalExceptionHandler handler;

  private DigestContext digestContext;

  @BeforeEach
  void setUp() {
    DigestSettings.reset();
    DigestContextHolder.clear();
    handler = new GlobalExceptionHandler();
    digestContext = DigestAccess.open(AccessSpec.of(Module.SYSTEM, "system.exception.test"));
    assertNotNull(digestContext);
  }

  @AfterEach
  void tearDown() {
    DigestAccess.close(digestContext);
    DigestContextHolder.clear();
    DigestSettings.reset();
  }

  @Test
  void handleExceptionShouldReturnServerErrorAndMarkFailure() {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v1/test");
    request.setQueryString("a=1");

    ResponseEntity<ResponseMeta> response = handler.handleException(
        new IllegalStateException("boom"), request);

    assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
    ResponseMeta<?> body = response.getBody();
    assertNotNull(body);
    assertEquals("Common.000001", body.getCode());
    assertEquals("请求失败", body.getMessage());
    assertNull(body.getData());
    assertEquals(Outcome.FAILURE, digestContext.getOutcome());
    assertEquals("Common.000001", digestContext.getErrorCode());
    assertEquals("boom", digestContext.getErrorMsg());
  }

  @Test
  void handleParamValidateExceptionShouldConcatFieldErrorsAndMarkReject() {
    MethodArgumentNotValidException exception = mock(MethodArgumentNotValidException.class);
    BindingResult bindingResult = mock(BindingResult.class);
    FieldError nameError = mock(FieldError.class);
    when(nameError.getField()).thenReturn("name");
    when(nameError.getDefaultMessage()).thenReturn("不能为空");
    FieldError ageError = mock(FieldError.class);
    when(ageError.getField()).thenReturn("age");
    when(ageError.getDefaultMessage()).thenReturn("必须大于0");
    when(bindingResult.getFieldErrors()).thenReturn(Arrays.asList(nameError, ageError));
    when(exception.getBindingResult()).thenReturn(bindingResult);

    ResponseEntity<ResponseMeta> response = handler.handleParamValidateException(exception);

    assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    ResponseMeta<?> body = response.getBody();
    assertNotNull(body);
    assertEquals("Common.000002", body.getCode());
    assertEquals("【name】 不能为空【age】 必须大于0", body.getMessage());
    assertNull(body.getData());
    assertEquals(Outcome.REJECT, digestContext.getOutcome());
    assertEquals("Common.000002", digestContext.getErrorCode());
    assertEquals("【name】 不能为空【age】 必须大于0", digestContext.getErrorMsg());
  }

  @Test
  void handleBusinessExceptionShouldMarkRejectWhenClientError() {
    CommonException exception = new CommonException("Work.100001", "状态不可变更", 400);

    ResponseEntity<ResponseMeta> response = handler.handleBusinessException(exception);

    assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    ResponseMeta<?> body = response.getBody();
    assertNotNull(body);
    assertEquals("Work.100001", body.getCode());
    assertEquals("状态不可变更", body.getMessage());
    assertEquals(Outcome.REJECT, digestContext.getOutcome());
    assertEquals("Work.100001", digestContext.getErrorCode());
    assertEquals("状态不可变更", digestContext.getErrorMsg());
  }

  @Test
  void handleBusinessExceptionShouldMarkFailureWhenServerError() {
    CommonException exception = new CommonException("Common.000099", "系统异常", 500);

    ResponseEntity<ResponseMeta> response = handler.handleBusinessException(exception);

    assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
    ResponseMeta<?> body = response.getBody();
    assertNotNull(body);
    assertEquals("Common.000099", body.getCode());
    assertEquals("系统异常", body.getMessage());
    assertEquals(Outcome.FAILURE, digestContext.getOutcome());
    assertEquals("Common.000099", digestContext.getErrorCode());
    assertEquals("系统异常", digestContext.getErrorMsg());
  }
}
