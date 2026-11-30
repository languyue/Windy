package com.zj.client.handler.feature.ability.redis;

import com.zj.plugin.loader.ExecuteDetailVo;
import com.zj.plugin.loader.Feature;
import com.zj.plugin.loader.FeatureDefine;
import com.zj.plugin.loader.ParamValueType;
import com.zj.plugin.loader.ParameterDefine;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.pool2.impl.GenericObjectPoolConfig;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;


/**
 * @author guyuelan
 * @since 2023/1/11
 */
@Slf4j
public class RedisFeature implements Feature {

  /**
   * 池上限不能低于用例线程池的最大并发（external-io 40），
   * 否则 40 个用例同时访问 Redis 时多出来的线程会在池上等到超时，池化反而变成功能退化
   */
  private static final int POOL_MAX_TOTAL = 40;
  private static final int POOL_MAX_IDLE = 4;
  private static final long POOL_MAX_WAIT_MILLIS = 3000L;
  private static final long EVICT_INTERVAL_MILLIS = 30_000L;

  /**
   * Feature 实例由 MethodInvoke 反射创建后长期驻留，连接池按地址缓存在实例上即可随实例复用
   */
  private final Map<String, JedisPool> poolMap = new ConcurrentHashMap<>();

  public ExecuteDetailVo setValue(String ip, Integer port, String key, String value,
      Integer timeout) {
    ExecuteDetailVo executeDetailVo = new ExecuteDetailVo();
    saveRequestParam(ip, port, key, value, timeout, executeDetailVo);
    try (Jedis jedis = getPool(ip, port).getResource()) {
      String result = jedis.setex(key, timeout, value);
      log.info("get request result={}", result);
      executeDetailVo.setStatus(true);
      executeDetailVo.setResBody(result);
    } catch (Exception e) {
      executeDetailVo.setStatus(false);
      executeDetailVo.setErrorMessage(e.getMessage());
      log.error("request redis error", e);
    }
    return executeDetailVo;
  }

  public ExecuteDetailVo getValue(String ip, Integer port,String key) {
    ExecuteDetailVo executeDetailVo = new ExecuteDetailVo();
    executeDetailVo.addRequestInfo("ip" , ip);
    executeDetailVo.addRequestInfo("port" , port);
    executeDetailVo.addRequestInfo("key" , key);

    try (Jedis jedis = getPool(ip, port).getResource()) {
      String result = jedis.get(key);
      executeDetailVo.setStatus(true);
      executeDetailVo.setResBody(result);
    }catch (Exception e){
      executeDetailVo.setStatus(false);
      executeDetailVo.setErrorMessage(e.getMessage());
      log.error("get redis error", e);
    }
    return executeDetailVo;
  }

  private JedisPool getPool(String ip, Integer port) {
    return poolMap.computeIfAbsent(ip + ":" + port, address -> newPool(ip, port));
  }

  private JedisPool newPool(String ip, Integer port) {
    GenericObjectPoolConfig poolConfig = new GenericObjectPoolConfig();
    poolConfig.setMaxTotal(POOL_MAX_TOTAL);
    poolConfig.setMaxIdle(POOL_MAX_IDLE);
    poolConfig.setBlockWhenExhausted(true);
    poolConfig.setMaxWaitMillis(POOL_MAX_WAIT_MILLIS);
    //定期剔除空闲连接，避免 Redis 服务端先断开时间超过 timeout 的连接后，从池里借出一条已经失效的连接
    poolConfig.setTestWhileIdle(true);
    poolConfig.setTimeBetweenEvictionRunsMillis(EVICT_INTERVAL_MILLIS);
    log.info("create redis pool ip={} port={}", ip, port);
    return new JedisPool(poolConfig, ip, port);
  }

  private static void saveRequestParam(String ip, Integer port, String key, String value, Integer timeout,
      ExecuteDetailVo executeDetailVo) {
    executeDetailVo.addRequestInfo("ip" , ip);
    executeDetailVo.addRequestInfo("port" , port);
    executeDetailVo.addRequestInfo("key" , key);
    executeDetailVo.addRequestInfo("value" , value);
    executeDetailVo.addRequestInfo("timeout" , timeout);
  }

  @Override
  public List<FeatureDefine> scanFeatureDefines() {
    FeatureDefine setDefine = getRedisSetDefine();
    FeatureDefine queryDefine = getRedisQueryDefine();
    return Arrays.asList(setDefine, queryDefine);
  }

  private FeatureDefine getRedisQueryDefine() {
    List<ParameterDefine> parameterDefines = new ArrayList<>();
    ParameterDefine ip = new ParameterDefine();
    ip.setParamKey("ip");
    ip.setType(ParamValueType.String.name());
    parameterDefines.add(ip);

    ParameterDefine port = new ParameterDefine();
    port.setParamKey("port");
    port.setType(ParamValueType.Integer.name());
    parameterDefines.add(port);

    ParameterDefine key = new ParameterDefine();
    key.setParamKey("key");
    key.setType(ParamValueType.String.name());
    parameterDefines.add(key);

    FeatureDefine featureDefine = new FeatureDefine();
    featureDefine.setSource(RedisFeature.class.getName());
    featureDefine.setDescription("Redis读操作");
    featureDefine.setMethod("getValue");
    featureDefine.setName("Redis-Query");
    featureDefine.setParams(parameterDefines);
    return featureDefine;
  }

  private FeatureDefine getRedisSetDefine() {
    List<ParameterDefine> parameterDefines = new ArrayList<>();
    ParameterDefine ip = new ParameterDefine();
    ip.setParamKey("ip");
    ip.setType(ParamValueType.String.name());
    parameterDefines.add(ip);

    ParameterDefine port = new ParameterDefine();
    port.setParamKey("port");
    port.setType(ParamValueType.Integer.name());
    parameterDefines.add(port);

    ParameterDefine key = new ParameterDefine();
    key.setParamKey("key");
    key.setType(ParamValueType.String.name());
    parameterDefines.add(key);

    ParameterDefine value = new ParameterDefine();
    value.setParamKey("value");
    value.setType(ParamValueType.String.name());
    parameterDefines.add(value);

    ParameterDefine timeout = new ParameterDefine();
    timeout.setParamKey("timeout");
    timeout.setType(ParamValueType.Integer.name());
    parameterDefines.add(timeout);

    FeatureDefine featureDefine = new FeatureDefine();
    featureDefine.setSource(RedisFeature.class.getName());
    featureDefine.setDescription("Redis写操作");
    featureDefine.setMethod("setValue");
    featureDefine.setName("Redis-Set");
    featureDefine.setParams(parameterDefines);
    return featureDefine;
  }
}
