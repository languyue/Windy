package com.zj.client.handler.feature.ability.kafka;

import com.zj.client.utils.ExceptionUtils;
import com.zj.plugin.loader.ExecuteDetailVo;
import com.zj.plugin.loader.Feature;
import com.zj.plugin.loader.FeatureDefine;
import com.zj.plugin.loader.ParamValueType;
import com.zj.plugin.loader.ParameterDefine;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.header.Header;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/1/6
 */
@Slf4j
public class KafkaFeature implements Feature {

  /**
   * 关闭时最多等这么久：无参 close 会一直等到消息发完（delivery.timeout.ms 默认 120 秒），
   * broker 不可达时会把用例线程卡死
   */
  private static final int CLOSE_TIMEOUT_SECONDS = 5;

  public ExecuteDetailVo startConsume(String address, String topic, String group) {
    ExecuteDetailVo executeDetailVo = new ExecuteDetailVo();
    saveRequestParam(executeDetailVo, address, topic, group);

    KafkaConsumer<String, String> consumer = null;
    try {
      consumer = buildConsumer(address, topic, group);
      ConsumerRecords<String, String> consumerRecords = consumer.poll(Duration.ofSeconds(100));

      List<KafkaResult> kafkaResults = new ArrayList<>();
      Iterator<ConsumerRecord<String, String>> iterator = consumerRecords.iterator();
      while (iterator.hasNext()) {
        ConsumerRecord<String, String> next = iterator.next();
        KafkaResult result = new KafkaResult();
        result.setKey(next.key());
        result.setTopic(next.topic());
        result.setValue(next.value());
        Map<String, String> headerMap = Arrays.stream(next.headers().toArray()).collect(
            Collectors.toMap(Header::key,
                header -> new String(header.value(), StandardCharsets.UTF_8)));
        result.setHeader(headerMap);
        kafkaResults.add(result);

        log.info("get consume result ={} headers={} value={} topic={}", next.key(), next.headers(),
            next.value(), next.topic());
      }
      executeDetailVo.setStatus(true);
      executeDetailVo.setResBody(kafkaResults);
      consumer.commitSync();
    } catch (Exception e) {
      executeDetailVo.setStatus(false);
      executeDetailVo.setErrorMessage(ExceptionUtils.getSimplifyError(e));
      log.error("startConsume invoke error", e);
    } finally {
      closeQuietly(consumer);
    }
    return executeDetailVo;
  }

  public ExecuteDetailVo produceMessage(String topic, String key, String value, Integer timeout,
      String address) {
    ExecuteDetailVo executeDetailVo = new ExecuteDetailVo();
    executeDetailVo.addRequestInfo("address" , address);
    executeDetailVo.addRequestInfo("topic" , topic);
    executeDetailVo.addRequestInfo("key" , key);
    executeDetailVo.addRequestInfo("value" , value);
    executeDetailVo.addRequestInfo("timeout" , timeout);
    KafkaProducer<String, String> producer = null;
    try {
      Properties props = new Properties();
      props.put("bootstrap.servers", address);
      props.put("key.serializer", "org.apache.kafka.common.serialization.StringSerializer");
      props.put("value.serializer", "org.apache.kafka.common.serialization.StringSerializer");

      producer = new KafkaProducer<String, String>(props);
      ProducerRecord<String, String> producerRecord = new ProducerRecord<>(topic, key, value);
      RecordMetadata recordMetadata = producer.send(producerRecord).get(timeout, TimeUnit.SECONDS);
      executeDetailVo.setStatus(true);
      executeDetailVo.setResBody(recordMetadata);
    } catch (Exception e) {
      executeDetailVo.setStatus(false);
      executeDetailVo.setErrorMessage(ExceptionUtils.getSimplifyError(e));
      log.error("produceMessage invoke error", e);
    } finally {
      closeQuietly(producer);
    }
    return executeDetailVo;
  }

  /**
   * Consumer/Producer 都必须在 finally 里关闭，否则 network 与 heartbeat 线程会永久驻留；
   * 关闭失败只影响资源回收，不能覆盖已经拿到的执行结果
   */
  private void closeQuietly(Consumer<String, String> consumer) {
    if (Objects.isNull(consumer)) {
      return;
    }
    try {
      consumer.close(Duration.ofSeconds(CLOSE_TIMEOUT_SECONDS));
    } catch (Exception e) {
      log.warn("close kafka consumer error={}", ExceptionUtils.getSimplifyError(e));
    }
  }

  private void closeQuietly(Producer<String, String> producer) {
    if (Objects.isNull(producer)) {
      return;
    }
    try {
      producer.close(Duration.ofSeconds(CLOSE_TIMEOUT_SECONDS));
    } catch (Exception e) {
      log.warn("close kafka producer error={}", ExceptionUtils.getSimplifyError(e));
    }
  }

  private void saveRequestParam(ExecuteDetailVo executeDetailVo, String address, String topic,
      String group) {
    executeDetailVo.addRequestInfo("address" , address);
    executeDetailVo.addRequestInfo("group" , group);
    executeDetailVo.addRequestInfo("topic" , topic);
  }

  private KafkaConsumer<String, String> buildConsumer(String address, String topic, String group) {
    Properties props = new Properties();
    props.put("bootstrap.servers", address);
    props.put("group.id", group);
    // Key 和 Value 的反序列化类
    props.put("key.deserializer", "org.apache.kafka.common.serialization.StringDeserializer");
    props.put("value.deserializer", "org.apache.kafka.common.serialization.StringDeserializer");
    KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props);
    consumer.subscribe(Arrays.asList(topic));
    return consumer;
  }

  @Override
  public List<FeatureDefine> scanFeatureDefines() {
    FeatureDefine sendDefine = getSendKafakDefine();
    FeatureDefine consumeDefine = getConsumeKafakDefine();
    return Arrays.asList(sendDefine, consumeDefine);
  }

  private FeatureDefine getConsumeKafakDefine() {
    FeatureDefine featureDefine = new FeatureDefine();
    featureDefine.setName("ConsumeKafka");
    featureDefine.setSource("com.zj.client.handler.feature.ability.kafka.KafkaFeature");
    featureDefine.setMethod("startConsume");
    featureDefine.setDescription("消费kafka消息");
    List<ParameterDefine> params = new ArrayList<>();
    ParameterDefine topic = new ParameterDefine();
    topic.setParamKey("topic");
    topic.setType(ParamValueType.String.name());
    topic.setDescription("topic");
    params.add(topic);

    ParameterDefine group = new ParameterDefine();
    group.setParamKey("group");
    group.setType(ParamValueType.String.name());
    group.setDescription("消费组");
    params.add(group);

    ParameterDefine address = new ParameterDefine();
    address.setParamKey("address");
    address.setType(ParamValueType.String.name());
    address.setDescription("kafka地址");
    params.add(address);
    featureDefine.setParams(params);
    return featureDefine;
  }

  private FeatureDefine getSendKafakDefine() {
    FeatureDefine featureDefine = new FeatureDefine();
    featureDefine.setName("SendKafka");
    featureDefine.setSource("com.zj.client.handler.feature.ability.kafka.KafkaFeature");
    featureDefine.setMethod("produceMessage");
    featureDefine.setDescription("发送kafka消息");
    List<ParameterDefine> params = new ArrayList<>();
    ParameterDefine topic = new ParameterDefine();
    topic.setParamKey("topic");
    topic.setType(ParamValueType.String.name());
    topic.setDescription("topic");
    params.add(topic);

    ParameterDefine key = new ParameterDefine();
    key.setParamKey("key");
    key.setType(ParamValueType.String.name());
    key.setDescription("key");
    params.add(key);

    ParameterDefine value = new ParameterDefine();
    value.setParamKey("value");
    value.setType(ParamValueType.String.name());
    value.setDescription("消息内容");
    params.add(value);

    ParameterDefine timeout = new ParameterDefine();
    timeout.setParamKey("timeout");
    timeout.setType(ParamValueType.Integer.name());
    timeout.setDescription("发送超时时间");
    params.add(timeout);

    ParameterDefine address = new ParameterDefine();
    address.setParamKey("address");
    address.setType(ParamValueType.String.name());
    address.setDescription("kafka地址");
    params.add(address);
    featureDefine.setParams(params);
    return featureDefine;
  }

}
