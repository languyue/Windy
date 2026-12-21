package com.zj.client.handler.pipeline.executer.vo;

import lombok.Data;

import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

/**
 * @author guyuelan
 * @since 2023/5/8
 */
@Data
public class QueryResponseModel {

  private volatile Integer status;

  private volatile Map<String, Object> context;

  /**
   * 日志列表会被构建线程追加、轮询线程读取，需要线程安全；
   * LinkedList 从头部裁剪是 O(1)，避免 ArrayList remove(0) 每次整体搬移
   */
  private List<String> message = Collections.synchronizedList(new LinkedList<>());

  /**
   * 节点返回的附加数据，供刷新上下文的断言比较使用，结构由各节点自行决定
   * */
  private volatile Map<String, Object> data;

  /**
   * 调用方可能传入 Arrays.asList / singletonList 等定长列表，
   * 后续断言失败还要追加比较明细，必须统一转成可变的线程安全列表
   */
  public void setMessage(List<String> message) {
    this.message = Collections.synchronizedList(
        message == null ? new LinkedList<>() : new LinkedList<>(message));
  }

  public void addMessage(String msg) {
    message.add(msg);
  }

  public void addAllMessage(List<String> msgList) {
    message.addAll(msgList);
  }
}
