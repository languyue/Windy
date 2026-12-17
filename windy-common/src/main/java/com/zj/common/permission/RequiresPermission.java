package com.zj.common.permission;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明控制台接口所需的权限点。
 *
 * <p>方法上的声明优先于类上的声明；未标注的接口继续走原有 URL 资源匹配兜底。</p>
 *
 * @author guyuelan
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequiresPermission {

    PermissionPoint value();
}
