package online.longlian.app.infra.storage;

import online.longlian.app.common.properties.StorageProperties;
import online.longlian.common.enumeration.StorageType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CloudStorageConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestStoragePropertiesConfig.class, CloudStorageConfiguration.class,
                    StorageServiceFactory.class, NullStorageService.class);

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(StorageProperties.class)
    static class TestStoragePropertiesConfig {
    }

    @ParameterizedTest
    @CsvSource(value = {
            "bucket, ap-guangzhou, sid, skey, true",
            "'', ap-guangzhou, sid, skey, false",
            "bucket, '', sid, skey, false",
            "bucket, ap-guangzhou, '', skey, false",
            "bucket, ap-guangzhou, sid, '', false",
            "null, ap-guangzhou, sid, skey, false",
            "'   ', ap-guangzhou, sid, skey, false"
    }, nullValues = "null")
    void shouldEvaluateCosConfigCompleteness(
            String bucket, String region, String secretId, String secretKey, boolean expected) {
        StorageProperties.CosConfig config = new StorageProperties.CosConfig();
        config.setBucket(bucket);
        config.setRegion(region);
        config.setSecretId(secretId);
        config.setSecretKey(secretKey);

        assertThat(config.isConfigured()).isEqualTo(expected);
    }

    @Test
    void shouldNotCreateCloudStorageBeansWhenUnconfigured() {
        contextRunner
                .withPropertyValues("storage.type=LOCAL")
                .run(context -> {
                    assertThat(context).doesNotHaveBean("cosStorageService");
                    StorageServiceFactory factory = context.getBean(StorageServiceFactory.class);
                    assertThat(factory.get(StorageType.NONE)).isInstanceOf(NullStorageService.class);
                    assertThatThrownBy(() -> factory.get(StorageType.COS))
                            .isInstanceOf(IllegalArgumentException.class);
                });
    }

    @Test
    void shouldNotCreateCloudStorageBeansWhenCredentialsAreBlank() {
        contextRunner
                .withPropertyValues(
                        "storage.type=LOCAL",
                        "storage.cos.bucket=",
                        "storage.cos.region=",
                        "storage.cos.secret-id=",
                        "storage.cos.secret-key=")
                .run(context -> assertThat(context).doesNotHaveBean("cosStorageService"));
    }

    @Test
    void shouldRegisterCosBeanWhenCosConfigured() {
        contextRunner
                .withPropertyValues(
                        "storage.type=COS",
                        "storage.cos.bucket=cos-bucket-1250000000",
                        "storage.cos.region=ap-guangzhou",
                        "storage.cos.secret-id=cos-sid",
                        "storage.cos.secret-key=cos-skey")
                .run(context -> {
                    assertThat(context).hasBean("cosStorageService");
                    StorageServiceFactory factory = context.getBean(StorageServiceFactory.class);
                    StorageService cos = factory.get(StorageType.COS);
                    assertThat(cos).isInstanceOf(CosStorageService.class);
                    assertThat(cos.getStorageType()).isEqualTo(StorageType.COS);
                    assertThat(cos.getResourceReadUrl("avatar/1.png"))
                            .contains("cos-bucket-1250000000")
                            .contains("avatar/1.png");
                });
    }

    @Test
    void shouldSkipRegistrationWhenCredentialsArePartiallyMissing() {
        contextRunner
                .withPropertyValues(
                        "storage.type=COS",
                        "storage.cos.bucket=cos-bucket-1250000000",
                        "storage.cos.region=ap-guangzhou",
                        "storage.cos.secret-id=cos-sid")
                .run(context -> assertThat(context).doesNotHaveBean("cosStorageService"));
    }
}
