package com.zj.service.service;

import java.net.InetSocketAddress;
import java.net.Socket;
import org.apache.commons.lang.StringUtils;

/**
 * 环境连接探测的通用网络工具：从 serverAddr 中解析首个地址并做 TCP 端口探测。
 */
public final class EnvironmentNetworkSupport {

  private static final int TCP_CONNECT_TIMEOUT_MILLIS = 3000;

  private EnvironmentNetworkSupport() {
  }

  /**
   * 多地址用逗号分隔时取第一个非空地址
   */
  public static String firstAddress(String serverAddr) {
    if (StringUtils.isBlank(serverAddr)) {
      return "";
    }
    String[] parts = serverAddr.split(",");
    for (String part : parts) {
      String addr = part.trim();
      if (!addr.isEmpty()) {
        return addr;
      }
    }
    return "";
  }

  /**
   * 去掉协议前缀
   */
  public static String stripScheme(String address) {
    if (address == null) {
      return "";
    }
    String addr = address.trim();
    String[] schemes = new String[]{"zookeeper://", "zk://", "http://", "https://"};
    for (String scheme : schemes) {
      if (addr.startsWith(scheme)) {
        addr = addr.substring(scheme.length());
        break;
      }
    }
    return addr;
  }

  /**
   * 对首个地址做 TCP 端口探测，地址未带端口时使用 defaultPort
   */
  public static boolean tcpReachable(String address, int defaultPort) {
    String addr = stripScheme(address);
    if (StringUtils.isBlank(addr)) {
      return false;
    }
    int slash = addr.indexOf('/');
    if (slash > 0) {
      addr = addr.substring(0, slash);
    }
    String host = addr;
    int port = defaultPort;
    int colon = addr.lastIndexOf(':');
    if (colon > 0 && addr.indexOf(':') == colon) {
      host = addr.substring(0, colon);
      try {
        port = Integer.parseInt(addr.substring(colon + 1));
      } catch (NumberFormatException e) {
        port = defaultPort;
      }
    }
    Socket socket = new Socket();
    try {
      socket.connect(new InetSocketAddress(host, port), TCP_CONNECT_TIMEOUT_MILLIS);
      return true;
    } catch (Exception e) {
      return false;
    } finally {
      try {
        socket.close();
      } catch (Exception ignore) {
        // 关闭失败忽略
      }
    }
  }
}
