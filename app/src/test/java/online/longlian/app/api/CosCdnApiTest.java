package online.longlian.app.api;

import org.springframework.test.context.TestPropertySource;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 共享 COS + CDN 签名配置的 API 测试元注解，确保同类测试命中同一个 Spring Context 缓存。
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@TestPropertySource(properties = {
        "storage.type=COS",
        "storage.cos.bucket=test-bucket",
        "storage.cos.region=ap-guangzhou",
        "storage.cos.secret-id=test-secret-id",
        "storage.cos.secret-key=test-secret-key",
        "storage.cdn.enabled=true",
        "storage.cdn.url-prefix=https://static.example.com",
        "storage.cdn.auth-key=test-cdn-key",
        "storage.cdn.auth-ttl-seconds=300",
        "storage.cdn.url-reuse-percent=80"
})
public @interface CosCdnApiTest {
}
