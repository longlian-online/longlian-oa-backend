package online.longlian.app.infra.storage;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import online.longlian.app.common.properties.StorageProperties;
import online.longlian.app.mapper.ResourceMapper;
import online.longlian.app.pojo.entity.Resource;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.Test;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StoragePresignedTtlTest {

    @Test
    void shouldSupportCustomTtlOnCosAndDefaultStorageService() {
        StorageProperties props = new StorageProperties();
        props.setPresignedUrlTtlSeconds(3600L);
        props.setCos(new StorageProperties.CosConfig());
        props.getCos().setSecretId("sid");
        props.getCos().setSecretKey("skey");
        props.getCos().setRegion("ap-guangzhou");
        props.getCos().setBucket("cos-bucket-1250000000");

        CosStorageService cosService = new CosStorageService(
                props.getCos(), props.getPresignedUrlTtlSeconds());
        try {
            assertThat(cosService.getResourceReadUrl("k/a.png", 604800L))
                    .contains("cos-bucket-1250000000")
                    .contains("k/a.png");
        } finally {
            cosService.destroy();
        }

        StorageService fallback = mock(StorageService.class);
        when(fallback.getResourceReadUrl("k/a.png")).thenReturn("https://local.example.com/a.png");
        when(fallback.getResourceReadUrl("k/a.png", 604800L)).thenCallRealMethod();
        assertThat(fallback.getResourceReadUrl("k/a.png", 604800L))
                .isEqualTo("https://local.example.com/a.png");

        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Resource.class);
        ResourceMapper resourceMapper = mock(ResourceMapper.class);
        when(resourceMapper.selectOne(any())).thenReturn(null);
        ResourceService resourceService = new ResourceService(
                resourceMapper, mock(StorageServiceFactory.class),
                mock(CdnUrlSigner.class), mock(LocalFileUrlSigner.class),
                props, Clock.systemUTC(), mock(ResourceReadMetadataCache.class));
        assertThat(resourceService.signReadUrlWithTtl(null, 60L)).isEmpty();
        assertThat(resourceService.signReadUrlWithTtl(999L, 60L)).isEmpty();
    }
}
