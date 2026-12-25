package com.zj.common.audit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记在控制器方法上，跳过类级 {@link AuditOperation} 的自动审计。
 *
 * <p>用于类级声明覆盖范围中包含的非用户写操作：使用 POST 的查询接口、外部系统回调等。</p>
 *
 * @author guyuelan
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AuditIgnore {
}
