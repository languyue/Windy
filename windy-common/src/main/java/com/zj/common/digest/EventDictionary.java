package com.zj.common.digest;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 事件字典：event 与成功/失败 message 模板。未注册的事件使用 "{event} {outcome}" 兜底。
 *
 * @author guyuelan
 */
public final class EventDictionary {

  private static final ConcurrentHashMap<String, Entry> EVENTS = new ConcurrentHashMap<>();

  static {
    registerDefaults();
  }

  private EventDictionary() {
  }

  public static void register(String event, String successMessage, String failureMessage) {
    if (event == null || event.trim().isEmpty()) {
      return;
    }
    EVENTS.put(event.trim(), new Entry(
        successMessage == null ? "" : successMessage,
        failureMessage == null ? "" : failureMessage));
  }

  public static String resolveMessage(DigestContext context) {
    if (context == null) {
      return "";
    }
    String customMessage = context.getMessage();
    if (customMessage != null && !customMessage.trim().isEmpty()) {
      return customMessage;
    }
    String event = context.getEvent() == null ? "" : context.getEvent();
    Outcome outcome = context.getOutcome() == null ? Outcome.SUCCESS : context.getOutcome();
    Entry entry = EVENTS.get(event);
    String template = null;
    if (entry != null) {
      if (outcome == Outcome.SUCCESS) {
        template = entry.successMessage;
      } else {
        template = entry.failureMessage.isEmpty() ? entry.successMessage : entry.failureMessage;
      }
    }
    if (template == null || template.isEmpty()) {
      return event + " " + outcome.code();
    }
    if (template.contains("{error_msg}")) {
      String errorMsg = context.getErrorMsg();
      template = template.replace("{error_msg}", errorMsg == null ? "" : errorMsg);
    }
    return template;
  }

  private static void registerDefaults() {
    register("pipeline.execute.trigger", "触发流水线执行", "触发流水线执行失败：{error_msg}");
    register("pipeline.execute.retry", "重试流水线执行", "重试流水线执行失败：{error_msg}");
    register("pipeline.execute.start", "流水线开始执行", "流水线执行启动失败：{error_msg}");
    register("pipeline.execute.finish", "流水线执行结束：成功", "流水线执行结束：{error_msg}");
    register("pipeline.node.start", "节点开始执行", "节点执行启动失败：{error_msg}");
    register("pipeline.node.finish", "节点执行结束：成功", "节点执行结束：{error_msg}");
    register("pipeline.node.stop", "节点停止执行", "节点停止失败：{error_msg}");
    register("pipeline.node.notify", "节点执行状态上报", "节点执行状态上报失败：{error_msg}");
    register("pipeline.artifact.register", "制品归档成功", "制品归档失败：{error_msg}");
    register("pipeline.deploy.finish", "部署完成", "部署失败：{error_msg}");
    register("pipeline.approval.decide", "审批处理完成", "审批处理失败：{error_msg}");
    register("pipeline.template.save", "流水线模板保存", "流水线模板保存失败：{error_msg}");
    register("workitem.demand.create", "需求创建", "需求创建失败：{error_msg}");
    register("workitem.demand.update", "需求更新", "需求更新失败：{error_msg}");
    register("workitem.demand.delete", "需求删除", "需求删除失败：{error_msg}");
    register("workitem.bug.create", "缺陷创建", "缺陷创建失败：{error_msg}");
    register("workitem.bug.update", "缺陷更新", "缺陷更新失败：{error_msg}");
    register("workitem.bug.status.change", "缺陷状态变更", "缺陷状态变更失败：{error_msg}");
    register("workitem.iteration.finish", "迭代完成", "迭代完成失败：{error_msg}");
    register("feature.execute.start", "用例执行开始", "用例执行启动失败：{error_msg}");
    register("feature.generate.start", "二方包构建开始", "二方包构建启动失败：{error_msg}");
    register("auth.login", "登录成功", "登录失败：{error_msg}");
    register("auth.logout", "登出成功", "登出失败：{error_msg}");
    register("auth.token.create", "API Token 创建", "API Token 创建失败：{error_msg}");
    register("auth.token.revoke", "API Token 吊销", "API Token 吊销失败：{error_msg}");
    register("auth.token.delete", "API Token 删除", "API Token 删除失败：{error_msg}");
    register("auth.token.admin.delete", "管理员删除 API Token", "管理员删除 API Token 失败：{error_msg}");
    register("system.notify.send", "事件通知发送", "事件通知发送失败：{error_msg}");
    register("system.notify.receive", "事件通知接收", "事件通知接收失败：{error_msg}");
    register("system.schedule.trigger", "定时任务执行", "定时任务执行失败：{error_msg}");
  }

  private static final class Entry {
    private final String successMessage;
    private final String failureMessage;

    private Entry(String successMessage, String failureMessage) {
      this.successMessage = successMessage;
      this.failureMessage = failureMessage;
    }
  }
}
