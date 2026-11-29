package com.zj.common.utils;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.UnknownHostException;
import java.util.Enumeration;
import java.util.Optional;

/**
 * @author guyuelan
 * @since 2023/5/15
 */
@Slf4j
public class IpUtils {

  public static String getLocalIP(){
    try {
      InetAddress inetAddress = findFirstNonLoopbackAddress();
      return inetAddress.getHostAddress();
    } catch (Exception e) {
      log.info("error get local ip", e);
    }
    return "unknown";
  }

  public static String getHostName(){
    try {
      InetAddress inetAddress = findFirstNonLoopbackAddress();
      return inetAddress.getHostName();
    } catch (Exception e) {
      log.info("error get local ip", e);
    }
    return "unknown";
  }

  /**
   * 枚举网卡是系统调用，本机地址在进程生命周期内不会变化，只解析一次即可。
   * 每个执行点、每次节点状态上报都会走到这里，不缓存等于把系统调用放大到请求量级。
   */
  private static volatile InetAddress cachedAddress;

  /**
   * 此处使用的Eureka获取IP的方式
   * */
  private static InetAddress findFirstNonLoopbackAddress() {
    InetAddress cached = cachedAddress;
    if (cached != null) {
      return cached;
    }
    InetAddress resolved = resolveFirstNonLoopbackAddress();
    // 解析失败不写缓存，网络栈未就绪时下次调用还能重试
    if (resolved != null) {
      cachedAddress = resolved;
    }
    return resolved;
  }

  private static InetAddress resolveFirstNonLoopbackAddress() {
    InetAddress result = null;
    try {
      int lowest = Integer.MAX_VALUE;
      for (Enumeration<NetworkInterface> nics = NetworkInterface
          .getNetworkInterfaces(); nics.hasMoreElements();) {
        NetworkInterface ifc = nics.nextElement();
        if (ifc.isUp()) {
          if (ifc.getIndex() < lowest || result == null) {
            lowest = ifc.getIndex();
          }
          else {
            continue;
          }

          for (Enumeration<InetAddress> addrs = ifc
              .getInetAddresses(); addrs.hasMoreElements();) {
            InetAddress address = addrs.nextElement();
            if (address instanceof Inet4Address
                && !address.isLoopbackAddress()) {
              result = address;
            }
          }
        }
      }
    }
    catch (IOException ex) {
      log.error("Cannot get first non-loopback address", ex);
    }

    return Optional.ofNullable(result).orElseGet(() -> {
      try {
        return InetAddress.getLocalHost();
      } catch (UnknownHostException e) {
        log.warn("Unable to retrieve localhost");
      }
      return null;
    });
  }
}
