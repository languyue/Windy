package com.zj.contract.support.exception;


/**
 * @author guyuelan
 * @since 2021/9/28
 */
public class ApiException extends CommonException {

    public ApiException(ErrorCode errorCode) {
        super(errorCode.getCode(), errorCode.getMessage(), errorCode.getHttpStatus());
    }

    public ApiException(ErrorCode errorCode, String content) {
        super(errorCode, content);
    }
}
