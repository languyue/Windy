package com.zj.service.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import org.junit.jupiter.api.Test;

/**
 * 环境连接探测网络工具回归：地址提取、协议前缀剥离与 TCP 端口探测。
 *
 * @author guyuelan
 */
public class EnvironmentNetworkSupportTest {

  @Test
  void firstAddressShouldPickFirstNonBlankSegment() {
    assertEquals("", EnvironmentNetworkSupport.firstAddress(null));
    assertEquals("", EnvironmentNetworkSupport.firstAddress("   "));
    assertEquals("10.0.0.1:8848",
        EnvironmentNetworkSupport.firstAddress(" 10.0.0.1:8848 , 10.0.0.2:8848 "));
    assertEquals("10.0.0.2:8848",
        EnvironmentNetworkSupport.firstAddress(" , ,10.0.0.2:8848"));
    assertEquals("", EnvironmentNetworkSupport.firstAddress(" , , "));
  }

  @Test
  void stripSchemeShouldRemoveKnownSchemes() {
    assertEquals("", EnvironmentNetworkSupport.stripScheme(null));
    assertEquals("", EnvironmentNetworkSupport.stripScheme("   "));
    assertEquals("h:2181", EnvironmentNetworkSupport.stripScheme("zookeeper://h:2181"));
    assertEquals("h:2181", EnvironmentNetworkSupport.stripScheme("zk://h:2181"));
    assertEquals("h:8848/nacos", EnvironmentNetworkSupport.stripScheme(" http://h:8848/nacos "));
    assertEquals("h:8848", EnvironmentNetworkSupport.stripScheme("https://h:8848"));
    assertEquals("ftp://h", EnvironmentNetworkSupport.stripScheme("ftp://h"));
  }

  @Test
  void tcpReachableShouldReturnFalseForBlankOrUnreachableAddress() throws Exception {
    assertFalse(EnvironmentNetworkSupport.tcpReachable(null, 80));
    assertFalse(EnvironmentNetworkSupport.tcpReachable("   ", 80));
    assertFalse(EnvironmentNetworkSupport.tcpReachable("http://", 80));
    int closedPort;
    try (ServerSocket socket = new ServerSocket(0)) {
      closedPort = socket.getLocalPort();
    }
    assertFalse(EnvironmentNetworkSupport.tcpReachable("127.0.0.1:" + closedPort, 80));
  }

  @Test
  void tcpReachableShouldConnectWithSchemePathAndFallbackPort() throws Exception {
    try (ServerSocket server = new ServerSocket(0)) {
      int port = server.getLocalPort();
      Thread acceptor = new Thread(() -> {
        for (int i = 0; i < 3; i++) {
          try (Socket socket = server.accept()) {
            // 只接受连接，连接建立即视为可达
          } catch (IOException ignore) {
            break;
          }
        }
      });
      acceptor.setDaemon(true);
      acceptor.start();

      assertTrue(EnvironmentNetworkSupport.tcpReachable("127.0.0.1:" + port, 1));
      assertTrue(EnvironmentNetworkSupport.tcpReachable(
          "http://127.0.0.1:" + port + "/health", 1));
      assertTrue(EnvironmentNetworkSupport.tcpReachable("127.0.0.1:not-a-port", port));
    }
  }
}
