package com.zj.remote.invoker;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zj.remote.trace.TidInterceptor;
import com.zj.common.utils.TraceUtils;
import com.zj.contract.support.json.ContractJson;
import com.zj.contract.support.json.WireJson;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.util.Collections;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
public class BaseEurekaAdapter {

    /**
     * 监控拉取的等待上限：单个实例超时后返回不可达占位，不阻塞整批结果
     */
    protected static final long MONITOR_TIMEOUT_SECONDS = 5L;

    protected static final String MONITOR_TIMEOUT_MESSAGE = "采集超时";

    private final RestTemplate restTemplate;
    private final okhttp3.MediaType mediaType = okhttp3.MediaType.get("application/json; charset=utf-8");
    protected final OkHttpClient okHttpClient = new OkHttpClient.Builder().connectTimeout(60,
            TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build();

    /**
     * 监控拉取专用客户端：3 秒短超时，单个不可达实例不能拖住整批节点的监控数据。
     * 与业务调用的 60 秒长超时客户端隔离，改短超时不会影响任务下发等正常链路
     */
    protected final OkHttpClient monitorOkHttpClient = new OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .writeTimeout(3, TimeUnit.SECONDS)
            .build();

    /**
     * 监控拉取的并行执行器：各实例独立请求、互不阻塞；守护线程不阻止进程退出
     */
    protected final ExecutorService monitorExecutor = Executors.newCachedThreadPool(new ThreadFactory() {
        private final AtomicInteger index = new AtomicInteger();

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "monitor-collect-" + index.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        }
    });

    public BaseEurekaAdapter(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    /**
     * 每次请求构造独立的headers，保证traceId是当前调用线程的
     * 如果使用singleton成员变量，traceId会被固定成首次请求的值
     * */
    private HttpHeaders requestHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(Collections.singletonList(MediaType.APPLICATION_JSON));
        headers.set(TidInterceptor.HTTP_HEADER_TRACE_ID, currentTraceId());
        return headers;
    }

    /**
     * 当前线程的 traceId。异步边界（通知发送线程、定时任务）没有链路上下文时，
     * 透传 null 会让下游重新生成新的 traceId 导致链路断开，这里兜底生成并写入当前线程，
     * 由调用方或线程池包装负责清理
     */
    protected String currentTraceId() {
        String traceId = TraceUtils.getTraceId();
        if (StringUtils.isBlank(traceId)) {
            TraceUtils.initTrace();
            traceId = TraceUtils.getTraceId();
        }
        return traceId;
    }

    /**
     * 直接按目标类型收发消息，序列化与反序列化交给消息转换器一次完成，
     * 调用方不再拿到字符串后手工 parse。
     *
     * @param url    请求地址
     * @param method 请求方法
     * @param body   请求体，GET/DELETE 传 null
     * @param type   期望的响应类型
     * @return 响应体，失败返回 null
     */
    protected <T> T exchange(String url, HttpMethod method, Object body, ParameterizedTypeReference<T> type) {
        HttpEntity<Object> request = new HttpEntity<>(body, requestHeaders());
        try {
            return restTemplate.exchange(url, method, request, type).getBody();
        } catch (Exception e) {
            log.error("exchange request error method={} url={}", method, url, e);
        }
        return null;
    }

    /**
     * 类型化的 POST：序列化交给消息转换器，调用方直接拿到目标对象
     */
    protected <T> T post(String url, Object body, ParameterizedTypeReference<T> type) {
        return exchange(url, HttpMethod.POST, body, type);
    }

    /**
     * 类型化的 GET
     */
    protected <T> T get(String url, ParameterizedTypeReference<T> type) {
        return exchange(url, HttpMethod.GET, null, type);
    }

    /**
     * 只关心是否送达的 POST：响应体在转换器层就丢弃，不再把报文当字符串带进业务代码
     *
     * @param url  请求地址
     * @param body 请求体
     * @return 响应是否 2xx
     */
    protected boolean postForSuccess(String url, Object body) {
        HttpEntity<Object> request = new HttpEntity<>(body, requestHeaders());
        try {
            return restTemplate.exchange(url, HttpMethod.POST, request, Void.class).getStatusCode().is2xxSuccessful();
        } catch (Exception e) {
            log.error("post request error url={}", url, e);
        }
        return false;
    }

    /**
     * 直连 IP 的 OkHttp 通道：响应体在这里按与 RestTemplate 相同的 wire 语义解析成对象，
     * 业务侧不再拿到字符串后自己 parse。响应体属于排障细节，降到 debug 避免每次轮询刷屏
     */
    protected <T> T readEntity(Response response, ParameterizedTypeReference<T> type) throws IOException {
        String responseBody = response.body().string();
        log.debug("response body = {}", responseBody);
        ObjectMapper mapper = WireJson.mapper();
        JavaType javaType = mapper.getTypeFactory().constructType(type.getType());
        return mapper.readValue(responseBody, javaType);
    }

    protected Response postWithIp(String url, Object data) {
        String traceId = currentTraceId();
        Request request = new Request.Builder().url(url).header(TidInterceptor.HTTP_HEADER_TRACE_ID, traceId)
                .post(RequestBody.create(mediaType, ContractJson.write(data))).build();
        try {
            Response response = okHttpClient.newCall(request).execute();
            log.info("notify master ip status result code={}", response.code());
            return response;
        } catch (Exception e) {
            log.error("request post with ip error ={}", e.toString());
        }
        return null;
    }

    protected Response getWithIp(String url) {
        String traceId = currentTraceId();
        Request request =
                new Request.Builder().url(url).get().header(TidInterceptor.HTTP_HEADER_TRACE_ID, traceId).build();
        try {
            Response response = okHttpClient.newCall(request).execute();
            log.info(" get response code={}", response.code());
            return response;
        } catch (Exception e) {
            log.error("request get with ip error ={}", e.toString());
        }
        return null;
    }

    /**
     * 监控专用的直连 IP 请求：走短超时客户端，失败只记 debug。
     * 节点不可达是监控的常态场景之一，不能每次轮询都刷一条 error 日志
     */
    protected Response getMonitorWithIp(String url) {
        String traceId = currentTraceId();
        Request request =
                new Request.Builder().url(url).get().header(TidInterceptor.HTTP_HEADER_TRACE_ID, traceId).build();
        try {
            Response response = monitorOkHttpClient.newCall(request).execute();
            if (response.code() >= 400) {
                log.debug("monitor request failed url={} code={}", url, response.code());
            }
            return response;
        } catch (Exception e) {
            log.debug("monitor request error url={} message={}", url, e.toString());
        }
        return null;
    }

    /**
     * 监控失败原因的短文本：优先用异常消息，没有则退化为类名
     */
    protected String monitorErrorMessage(Throwable throwable) {
        if (Objects.isNull(throwable)) {
            return "采集异常";
        }
        return Objects.isNull(throwable.getMessage()) ? throwable.getClass().getSimpleName()
                : throwable.getMessage();
    }
}
