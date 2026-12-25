package com.zj.common.audit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 业务操作审计声明。
 *
 * <p>可标注在控制器方法上精确声明一次操作，也可标注在控制器类上作为类内写操作的默认审计配置：
 * 类级声明只记录 POST/PUT/DELETE/PATCH 请求；action 缺省时按
 * {@code <类级 action 前缀>.<方法名短横线>} 自动生成；方法级声明优先于类级声明，
 * 未声明的字段（如 targetType）回退到类级配置。</p>
 *
 * @author guyuelan
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AuditOperation {

    /**
     * 事件类别
     */
    AuditCategory category() default AuditCategory.ADMIN;

    /**
     * 事件动作；为空时由类级动作前缀与方法名自动生成
     */
    String action() default "";

    /**
     * 操作对象类型
     */
    String targetType() default "";

    /**
     * 操作对象ID，支持 SpEL 表达式
     */
    String targetId() default "";

    /**
     * 操作对象名称，支持 SpEL 表达式
     */
    String targetName() default "";

    /**
     * 风险级别
     */
    AuditRiskLevel riskLevel() default AuditRiskLevel.MEDIUM;

    /**
     * 是否记录脱敏后的方法参数详情
     */
    boolean recordDetail() default true;
}
