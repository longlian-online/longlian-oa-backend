package online.longlian.app.infra.storage;

import online.longlian.app.common.properties.StorageProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StoragePresignedTtlTest {

    @Test
    void shouldSupportCustomTtlOnCosOssAndDefaultStorageService() throws Exception {
        StorageProperties props = new StorageProperties();
        props.setPresignedUrlTtlSeconds(3600L);
        props.setCos(new StorageProperties.CosConfig());
        props.getCos().setSecretId("sid");
        props.getCos().setSecretKey("skey");
        props.getCos().setRegion("ap-guangzhou");
        props.getCos().setBucket("cos-bucket-1250000000");

        props.setOss(new StorageProperties.OssConfig());
        props.getOss().setSecretId("sid");
        props.getOss().setSecretKey("skey");
        props.getOss().setRegion("ap-shanghai");
        props.getOss().setBucket("oss-bucket-1250000000");

        CosStorageService cosService = new CosStorageService(props);
        try {
            assertThat(cosService.getResourceReadUrl("k/a.png", 604800L))
                    .contains("cos-bucket-1250000000")
                    .contains("k/a.png");
        } finally {
            cosService.destroy();
        }

        OssStorageService ossService = new OssStorageService(props);
        try {
            assertThat(ossService.getResourceReadUrl("k/a.png", 604800L))
                    .contains("oss-bucket-1250000000")
                    .contains("k/a.png");
        } finally {
            ossService.destroy();
        }

        StorageService fallback = mock(StorageService.class);
        when(fallback.getResourceReadUrl("k/a.png")).thenReturn("https://local.example.com/a.png");
        when(fallback.getResourceReadUrl("k/a.png", 604800L)).thenCallRealMethod();
        assertThat(fallback.getResourceReadUrl("k/a.png", 604800L))
                .isEqualTo("https://local.example.com/a.png");
    }
}
