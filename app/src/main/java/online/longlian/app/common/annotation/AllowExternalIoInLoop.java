package online.longlian.app.common.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 显式声明该方法确有特殊理由需要在循环或迭代回调中访问外部资源（数据库、HTTP、Redis、对象存储远程 IO、邮件等）。
 * <p>
 * 由 {@code ExternalIoInLoopRulesTest} 字节码门禁校验：{@link #reason()} 必须填写具体原因，禁止留空。
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.CLASS)
public @interface AllowExternalIoInLoop {

    /**
     * 说明无法批量处理或必须循环调用外部资源的具体原因（如游标分页、冲突重试、外部接口无批量能力等）。
     */
    String reason();
}
