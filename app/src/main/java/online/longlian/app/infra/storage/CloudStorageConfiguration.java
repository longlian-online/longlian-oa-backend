package online.longlian.app.infra.storage;

import online.longlian.app.common.properties.StorageProperties;
import online.longlian.common.enumeration.StorageType;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * 按配置按需注册腾讯云 COS 协议的对象存储策略（{@link StorageType#COS} 与历史兼容的 {@link StorageType#OSS}），
 * 避免未启用云存储时无条件创建空凭证 {@code COSClient} 连接池。
 */
@Configuration(proxyBeanMethods = false)
class CloudStorageConfiguration {

    @Bean
    @Conditional(CosConfiguredCondition.class)
    CosStorageService cosStorageService(StorageProperties storageProperties) {
        return new CosStorageService(
                StorageType.COS,
                storageProperties.getCos(),
                storageProperties.getPresignedUrlTtlSeconds());
    }

    @Bean
    @Conditional(OssConfiguredCondition.class)
    CosStorageService ossStorageService(StorageProperties storageProperties) {
        return new CosStorageService(
                StorageType.OSS,
                storageProperties.getOss(),
                storageProperties.getPresignedUrlTtlSeconds());
    }

    private static boolean isConfigured(
            ConditionContext context,
            String prefix,
            Class<? extends StorageProperties.CosConfig> targetType) {
        return Binder.get(context.getEnvironment())
                .bind(prefix, targetType)
                .map(StorageProperties.CosConfig::isConfigured)
                .orElse(false);
    }

    static class CosConfiguredCondition implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return isConfigured(context, "storage.cos", StorageProperties.CosConfig.class);
        }
    }

    static class OssConfiguredCondition implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return isConfigured(context, "storage.oss", StorageProperties.OssConfig.class);
        }
    }
}
