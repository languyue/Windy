package com.zj.client.utils;

import com.zj.client.service.BuildProcessRegistry;
import com.zj.contract.support.exception.ExecuteException;
import lombok.extern.slf4j.Slf4j;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 受控子进程执行器：统一处理输出流合并、输出回调、尾部日志采集以及超时/取消杀进程树。
 *
 * <p>maven-invoker 每执行一次都会 fork 一个新的 maven JVM，无法取消也没有超时；
 * 这里直接用受控进程执行，同一份 maven 进程可以按节点超时和停止指令及时杀掉</p>
 */
@Slf4j
public class ProcessExecutor {

  private static final long JOIN_TIMEOUT_MILLIS = 3000L;
  private static final long KILL_JOIN_TIMEOUT_MILLIS = 1000L;
  private static final int MAX_TAIL_LINE_LENGTH = 500;
  private static final AtomicInteger READER_INDEX = new AtomicInteger();

  private ProcessExecutor() {
  }

  public static Result execute(List<String> command, File workDir, Map<String, String> env,
      long timeoutMillis, Consumer<String> outputConsumer,
      BuildProcessRegistry.BuildProcess processToken, int tailLimit) {
    if (Objects.nonNull(processToken) && processToken.isCancelled()) {
      return Result.cancelled();
    }

    ProcessBuilder processBuilder = new ProcessBuilder(command);
    if (Objects.nonNull(workDir)) {
      processBuilder.directory(workDir);
    }
    if (Objects.nonNull(env) && !env.isEmpty()) {
      processBuilder.environment().putAll(env);
    }
    processBuilder.redirectErrorStream(true);

    Process process;
    try {
      process = processBuilder.start();
    } catch (IOException e) {
      throw new ExecuteException("启动构建命令失败: " + e.getMessage());
    }

    Deque<String> tail = new ArrayDeque<>(Math.max(1, tailLimit));
    Thread readerThread = new Thread(
        () -> readOutput(process, outputConsumer, tail, tailLimit),
        "build-output-reader-" + READER_INDEX.incrementAndGet());
    readerThread.setDaemon(true);
    readerThread.start();

    if (Objects.nonNull(processToken)) {
      processToken.attach(process);
    }

    boolean finished = false;
    boolean timedOut = false;
    boolean cancelled = false;
    long deadline = timeoutMillis > 0 ? System.currentTimeMillis() + timeoutMillis : Long.MAX_VALUE;
    try {
      while (true) {
        if (Objects.nonNull(processToken) && processToken.isCancelled()) {
          cancelled = true;
          BuildProcessRegistry.destroyProcessTree(process);
          break;
        }
        long remaining = deadline - System.currentTimeMillis();
        if (remaining <= 0) {
          timedOut = true;
          BuildProcessRegistry.destroyProcessTree(process);
          break;
        }
        long waitMillis = Math.min(remaining, 200L);
        if (process.waitFor(waitMillis, TimeUnit.MILLISECONDS)) {
          finished = true;
          break;
        }
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      cancelled = true;
      BuildProcessRegistry.destroyProcessTree(process);
    } finally {
      if (Objects.nonNull(processToken)) {
        processToken.detach(process);
      }
    }

    waitReaderThread(readerThread, process, timedOut || cancelled);

    int exitCode = -1;
    if (!timedOut && !cancelled) {
      if (finished) {
        try {
          exitCode = process.exitValue();
        } catch (IllegalThreadStateException e) {
          exitCode = -1;
        }
      } else {
        try {
          exitCode = process.waitFor();
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        }
      }
    }

    List<String> tailLines;
    synchronized (tail) {
      tailLines = new ArrayList<>(tail);
    }
    return new Result(exitCode, timedOut, cancelled, tailLines);
  }

  private static void readOutput(Process process, Consumer<String> outputConsumer,
      Deque<String> tail, int tailLimit) {
    try (BufferedReader reader = new BufferedReader(
        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
      String line;
      while ((line = reader.readLine()) != null) {
        if (Objects.nonNull(outputConsumer)) {
          try {
            outputConsumer.accept(line);
          } catch (Exception e) {
            log.debug("handle build output error", e);
          }
        }
        if (tailLimit > 0) {
          String tailLine = line.length() > MAX_TAIL_LINE_LENGTH
              ? line.substring(0, MAX_TAIL_LINE_LENGTH) : line;
          synchronized (tail) {
            while (tail.size() >= tailLimit) {
              tail.pollFirst();
            }
            tail.addLast(tailLine);
          }
        }
      }
    } catch (IOException e) {
      log.debug("read process output error", e);
    }
  }

  private static void waitReaderThread(Thread readerThread, Process process, boolean aborted) {
    try {
      if (aborted) {
        readerThread.join(KILL_JOIN_TIMEOUT_MILLIS);
      } else {
        readerThread.join(JOIN_TIMEOUT_MILLIS);
      }
      if (readerThread.isAlive()) {
        //进程已被杀但输出流未关闭时，主动关闭流唤醒读线程
        try {
          process.getInputStream().close();
        } catch (IOException e) {
          log.debug("close process input stream error", e);
        }
        readerThread.join(KILL_JOIN_TIMEOUT_MILLIS);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  public static class Result {
    private final int exitCode;
    private final boolean timedOut;
    private final boolean cancelled;
    private final List<String> tailLines;

    public Result(int exitCode, boolean timedOut, boolean cancelled, List<String> tailLines) {
      this.exitCode = exitCode;
      this.timedOut = timedOut;
      this.cancelled = cancelled;
      this.tailLines = Collections.unmodifiableList(tailLines);
    }

    public static Result cancelled() {
      return new Result(-1, false, true, Collections.emptyList());
    }

    public int getExitCode() {
      return exitCode;
    }

    public boolean isTimedOut() {
      return timedOut;
    }

    public boolean isCancelled() {
      return cancelled;
    }

    public boolean isSuccess() {
      return !timedOut && !cancelled && exitCode == 0;
    }

    public List<String> getTailLines() {
      return tailLines;
    }

    public String tailSummary(int maxLines) {
      if (tailLines.isEmpty() || maxLines <= 0) {
        return "";
      }
      int from = Math.max(0, tailLines.size() - maxLines);
      return tailLines.subList(from, tailLines.size()).stream()
          .collect(Collectors.joining("\n"));
    }
  }
}
