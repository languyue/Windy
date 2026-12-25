package com.zj.client.config;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.core.DefaultDockerClientConfig;
import com.github.dockerjava.core.DockerClientBuilder;
import com.github.dockerjava.core.DockerClientConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * DockerClient 单例：内部持有 HTTP 连接池与后台线程，
 * 每次构建都新建且不关闭会把连接和线程泄漏掉，容器长时间运行后出现资源耗尽
 */
@Slf4j
@Component
public class DockerClientHolder implements DisposableBean {

  private volatile DockerClient dockerClient;

  public DockerClient getClient() {
    DockerClient client = dockerClient;
    if (Objects.isNull(client)) {
      synchronized (this) {
        client = dockerClient;
        if (Objects.isNull(client)) {
          DockerClientConfig config = DefaultDockerClientConfig.createDefaultConfigBuilder().build();
          client = DockerClientBuilder.getInstance(config).build();
          dockerClient = client;
        }
      }
    }
    return client;
  }

  @Override
  public void destroy() {
    DockerClient client = dockerClient;
    if (Objects.nonNull(client)) {
      try {
        client.close();
        log.info("closed docker client");
      } catch (Exception e) {
        log.warn("close docker client error", e);
      }
    }
  }
}
