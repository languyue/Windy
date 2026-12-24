package com.zj.pipeline.git;

import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Headers;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Duration;
import java.util.Collections;
import java.util.Map;

/**
 * @author guyuelan
 * @since 2023/3/10
 */
@Slf4j
@Component
public class GitRequestProxy {

  public static final MediaType CONTENT_TYPE = MediaType.parse("application/json");
  OkHttpClient okHttpClient = new OkHttpClient.Builder().readTimeout(Duration.ofMinutes(1))
      .connectTimeout(Duration.ofSeconds(30)).build();


  public String get(String path, Map<String, String> headers) {
    Request request = new Request.Builder().url(path).headers(Headers.of(headers)).get()
        .build();
    try {
      Response execute = okHttpClient.newCall(request).execute();
      String response = execute.body().string();
      checkResponseCode(execute, response);
      return response;
    } catch (IOException e) {
      throw new ApiException(ErrorCode.REQUEST_GIT_SERVER_FAILED);
    }
  }

  public Response getWithResponse(String path, Map<String, String> headers) {
    Request request = new Request.Builder().url(path).headers(Headers.of(headers)).get()
            .build();
    try {
        return okHttpClient.newCall(request).execute();
    } catch (IOException e) {
      throw new ApiException(ErrorCode.REQUEST_GIT_SERVER_FAILED);
    }
  }

  public String post(String path, String body, Map<String, String> headers) {
    RequestBody requestBody = RequestBody.create(CONTENT_TYPE, body == null ? "" : body);
    Request request = new Request.Builder().url(path).headers(Headers.of(headers))
        .post(requestBody).build();
    try {
      Response execute = okHttpClient.newCall(request).execute();
      String string = execute.body().string();
      checkResponseCode(execute, string);
      return string;
    } catch (IOException e) {
      throw new ApiException(ErrorCode.REQUEST_GIT_SERVER_FAILED);
    }
  }

  public String put(String path, String body) {
    return put(path, body, Collections.emptyMap());
  }

  public String put(String path, String body, Map<String, String> headers) {
    RequestBody requestBody = RequestBody.create(CONTENT_TYPE, body == null ? "" : body);
    Request request = new Request.Builder().url(path).headers(Headers.of(headers)).put(requestBody).build();
    return execute(request);
  }

  public String patch(String path, String body, Map<String, String> headers) {
    RequestBody requestBody = RequestBody.create(CONTENT_TYPE, body == null ? "" : body);
    Request request = new Request.Builder().url(path).headers(Headers.of(headers)).patch(requestBody).build();
    return execute(request);
  }

  public String delete(String path, Map<String, String> headers) {
    Request request = new Request.Builder().url(path).headers(Headers.of(headers))
        .delete().build();
    try {
      return execute(request);
    } catch (ApiException e) {
      log.error("request git serve error", e);
      throw new ApiException(ErrorCode.REQUEST_GIT_SERVER_FAILED);
    }
  }

  private String execute(Request request) {
    try {
      Response execute = okHttpClient.newCall(request).execute();
      String string = execute.body().string();
      checkResponseCode(execute, string);
      return string;
    } catch (IOException e) {
      log.error("request git serve error", e);
      throw new ApiException(ErrorCode.REQUEST_GIT_SERVER_FAILED);
    }
  }

  private static void checkResponseCode(Response execute, String response) {
    if (!execute.isSuccessful()){
      log.info("request git response code is fail result={}", response);
      throw new ApiException(ErrorCode.REQUEST_GIT_SERVER_FAILED);
    }
  }
}
