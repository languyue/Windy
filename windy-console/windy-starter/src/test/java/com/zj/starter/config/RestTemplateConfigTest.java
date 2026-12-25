package com.zj.starter.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.contract.support.json.WireJson;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.converter.json.GsonHttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.web.client.RestTemplate;

/**
 * RestTemplate 配置测试：锁定出站报文统一使用 UTF-8 字符串转换器与契约层 WireJson 序列化配置，
 * 并移除默认 ISO 字符串转换器及 Gson/Jackson 默认转换器。
 *
 * @author guyuelan
 */
public class RestTemplateConfigTest {

  @Test
  void getTemplateShouldUseUtf8StringConverterAndWireJsonMapper() {
    RestTemplate restTemplate = new RestTemplateConfig().getTemplate(Collections.emptyList());

    List<HttpMessageConverter<?>> converters = restTemplate.getMessageConverters();
    assertTrue(converters.get(1) instanceof StringHttpMessageConverter);
    assertTrue(converters.stream().noneMatch(GsonHttpMessageConverter.class::isInstance));

    List<StringHttpMessageConverter> stringConverters = converters.stream()
        .filter(StringHttpMessageConverter.class::isInstance)
        .map(StringHttpMessageConverter.class::cast)
        .collect(Collectors.toList());
    assertEquals(2, stringConverters.size());
    stringConverters.forEach(
        converter -> assertEquals(StandardCharsets.UTF_8, converter.getDefaultCharset()));

    List<MappingJackson2HttpMessageConverter> jacksonConverters = converters.stream()
        .filter(MappingJackson2HttpMessageConverter.class::isInstance)
        .map(MappingJackson2HttpMessageConverter.class::cast)
        .collect(Collectors.toList());
    assertEquals(1, jacksonConverters.size());
    MappingJackson2HttpMessageConverter jacksonConverter = jacksonConverters.get(0);
    assertSame(WireJson.mapper(), jacksonConverter.getObjectMapper());
    assertEquals(Collections.singletonList(MediaType.APPLICATION_JSON),
        jacksonConverter.getSupportedMediaTypes());
  }
}
