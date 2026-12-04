package online.longlian.app.infra.storage;

import online.longlian.app.common.properties.StorageProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * 按配置按需注册腾讯云 COS 对象存储策略，
 * 避免未启用云存储时无条件创建空凭证 {@code COSClient} 连接池。
 */
@Configuration(proxyBeanMethods = false)
class CloudStorageConfiguration {

    @Bean
    @Conditional(CosConfiguredCondition.class)
    CosStorageService cosStorageService(StorageProperties storageProperties) {
        return new CosStorageService(
                storageProperties.getCos(),
                storageProperties.getPresignedUrlTtlSeconds());
    }

    static class CosConfiguredCondition implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return Binder.get(context.getEnvironment())
                    .bind("storage.cos", StorageProperties.CosConfig.class)
                    .map(StorageProperties.CosConfig::isConfigured)
                    .orElse(false);
        }
    }
}
