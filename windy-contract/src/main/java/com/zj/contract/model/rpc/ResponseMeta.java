package com.zj.contract.model.rpc;

import com.zj.contract.support.exception.ErrorCode;
import lombok.Data;

/**
 * @author guyuelan
 * @since 2021/9/28
 */
@Data
public class ResponseMeta<T> {

  private String code;

  private String message;

  private T data;

  public ResponseMeta() {
  }

  public ResponseMeta(String code, String message, T data) {
    this.code = code;
    this.message = message;
    this.data = data;
  }

  public ResponseMeta(String code, String message) {
    this.code = code;
    this.message = message;
  }

  public ResponseMeta(ErrorCode code, T data) {
    this.code = code.getCode();
    this.message = code.getMessage();
    this.data = data;
  }

  public ResponseMeta(ErrorCode code) {
    this.code = code.getCode();
    this.message = code.getMessage();
  }
}
