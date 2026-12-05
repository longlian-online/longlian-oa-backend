package online.longlian.app.common.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明该接口仅限当前组织的 ORG_OWNER（组织所有者）访问。
 * 可标注在 Controller 类或方法上，方法级注解覆盖类级注解。
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequireOrgOwner {
}
