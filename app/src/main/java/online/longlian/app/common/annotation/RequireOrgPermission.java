package online.longlian.app.common.annotation;

import online.longlian.app.common.enumeration.OrgPermission;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明访问该接口所需的组织权限。
 * 可标注在 Controller 类或方法上，方法级注解覆盖类级注解；
 * 配置多个权限时采用 OR 语义（满足任一权限即放行）。
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequireOrgPermission {
    OrgPermission[] value();
}
