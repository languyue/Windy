package com.zj.service.service;

import com.jcraft.jsch.ChannelExec;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.Session;
import com.zj.contract.model.pipeline.SSHParams;
import com.zj.service.entity.EnvironmentCheckResult;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

/**
 * 环境管理使用的 SSH 执行器：连通性检测、目录创建/校验以及归档时的进程清理。
 */
@Slf4j
@Component
public class EnvironmentSshExecutor {

  private static final int CONNECT_TIMEOUT_MILLIS = 8000;

  private static final int COMMAND_TIMEOUT_MILLIS = 10000;

  public EnvironmentCheckResult checkConnect(SSHParams params) {
    if (!complete(params)) {
      return EnvironmentCheckResult.of(false, "SSH 连接参数不完整");
    }
    Session session = null;
    try {
      session = open(params);
      return EnvironmentCheckResult.of(true, "SSH 连接正常");
    } catch (Exception e) {
      return EnvironmentCheckResult.of(false, "SSH 连接失败：" + e.getMessage());
    } finally {
      disconnect(session);
    }
  }

  public EnvironmentCheckResult checkDirectory(SSHParams params, String dir) {
    if (!complete(params)) {
      return EnvironmentCheckResult.of(false, "SSH 连接参数不完整");
    }
    if (StringUtils.isBlank(dir)) {
      return EnvironmentCheckResult.of(true, "SSH 目录未配置");
    }
    try {
      ExecResult result = exec(params, "test -d " + quote(dir));
      if (result.exitCode == 0) {
        return EnvironmentCheckResult.of(true, "SSH 目录正常：" + dir);
      }
      return EnvironmentCheckResult.of(false, "SSH 目录不存在：" + dir);
    } catch (Exception e) {
      return EnvironmentCheckResult.of(false, "SSH 连接失败：" + e.getMessage());
    }
  }

  /**
   * 创建远程目录，成功返回 null，失败返回错误信息
   */
  public String makeDirectory(SSHParams params, String dir) {
    if (!complete(params)) {
      return "SSH 连接参数不完整";
    }
    if (StringUtils.isBlank(dir)) {
      return "SSH 目录不能为空";
    }
    try {
      ExecResult result = exec(params, "mkdir -p " + quote(dir) + " 2>&1");
      if (result.exitCode == 0) {
        return null;
      }
      return EnvironmentTimeSupport.truncate(
          "创建目录失败：" + StringUtils.defaultString(result.output).trim(), 200);
    } catch (Exception e) {
      return "SSH 执行失败：" + e.getMessage();
    }
  }

  /**
   * 归档清理：停掉目录下的进程并删除目录（尽力而为）
   */
  public void removeDirectoryAndStopProcess(SSHParams params, String dir) {
    if (!complete(params) || StringUtils.isBlank(dir)) {
      return;
    }
    try {
      String command = "pkill -f " + quote(dir + "/") + " >/dev/null 2>&1 || true; rm -rf "
          + quote(dir) + " >/dev/null 2>&1 || true";
      exec(params, command);
    } catch (Exception e) {
      log.warn("ssh cleanup directory failed dir={} message={}", dir, e.getMessage());
    }
  }

  private boolean complete(SSHParams params) {
    return Objects.nonNull(params) && StringUtils.isNotBlank(params.getSshIp())
        && StringUtils.isNotBlank(params.getUser());
  }

  private Session open(SSHParams params) throws Exception {
    JSch jsch = new JSch();
    int port = Objects.isNull(params.getSshPort()) ? 22 : params.getSshPort();
    Session session = jsch.getSession(params.getUser(), params.getSshIp(), port);
    if (Objects.nonNull(params.getPassword())) {
      session.setPassword(params.getPassword());
    }
    session.setConfig("StrictHostKeyChecking", "no");
    session.setConfig("PreferredAuthentications", "password,keyboard-interactive");
    session.connect(CONNECT_TIMEOUT_MILLIS);
    return session;
  }

  private ExecResult exec(SSHParams params, String command) throws Exception {
    Session session = open(params);
    ChannelExec channel = null;
    try {
      channel = (ChannelExec) session.openChannel("exec");
      channel.setCommand(command);
      InputStream stdout = channel.getInputStream();
      InputStream stderr = channel.getErrStream();
      channel.connect(CONNECT_TIMEOUT_MILLIS);
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      byte[] buffer = new byte[1024];
      long deadline = System.currentTimeMillis() + COMMAND_TIMEOUT_MILLIS;
      while (true) {
        drain(stdout, output, buffer);
        drain(stderr, output, buffer);
        if (channel.isClosed()) {
          drain(stdout, output, buffer);
          drain(stderr, output, buffer);
          break;
        }
        if (System.currentTimeMillis() > deadline) {
          log.warn("ssh command timeout command={}", command);
          break;
        }
        Thread.sleep(50);
      }
      ExecResult result = new ExecResult();
      result.exitCode = channel.getExitStatus();
      result.output = new String(output.toByteArray(), StandardCharsets.UTF_8);
      return result;
    } finally {
      if (Objects.nonNull(channel)) {
        channel.disconnect();
      }
      disconnect(session);
    }
  }

  private void drain(InputStream input, ByteArrayOutputStream output, byte[] buffer)
      throws Exception {
    if (Objects.isNull(input)) {
      return;
    }
    while (input.available() > 0) {
      int length = input.read(buffer);
      if (length > 0) {
        output.write(buffer, 0, length);
      }
    }
  }

  private void disconnect(Session session) {
    if (Objects.isNull(session)) {
      return;
    }
    try {
      session.disconnect();
    } catch (Exception ignore) {
      // 断开失败忽略
    }
  }

  private String quote(String value) {
    return "'" + value.replace("'", "'\\''") + "'";
  }

  private static class ExecResult {

    private int exitCode;

    private String output;
  }
}
