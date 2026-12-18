package com.zj.common.digest;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明 HTTP 入口的摘要日志事件；方法上的声明优先于类上的声明。
 *
 * @author guyuelan
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface DigestEvent {

  Module module();

  String event();

  double sampleRate() default 1.0;
}
