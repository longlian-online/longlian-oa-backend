package online.longlian.app.infra.storage;

import com.qcloud.cos.COSClient;
import com.qcloud.cos.exception.CosServiceException;
import com.qcloud.cos.model.ObjectMetadata;
import online.longlian.app.common.properties.StorageProperties;
import online.longlian.app.mapper.ResourceMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CosStorageServiceTest {

    @Mock
    private ResourceMapper resourceMapper;

    @Test
    void shouldHandleNullStorageResizePresetAndEmptyDeprecationIds() {
        NullStorageService nullStorage = new NullStorageService();
        assertThat(nullStorage.getResourceReadUrl("k", "a.txt")).isEmpty();
        assertThat(nullStorage.findContentLength("k")).isEmpty();

        assertThat(ImageResizePreset.AVATAR.getParam()).isNotBlank();

        ResourceDeprecationService deprecationService = new ResourceDeprecationService(resourceMapper);
        assertThat(deprecationService.deprecatedIds(null)).isEmpty();
        assertThat(deprecationService.deprecatedIds(List.of())).isEmpty();
    }

    @Test
    void shouldHandleSuccess404AndServerErrorOnFindContentLength() {
        StorageProperties props = new StorageProperties();
        StorageProperties.CosConfig cosCfg = new StorageProperties.CosConfig();
        cosCfg.setSecretId("id");
        cosCfg.setSecretKey("key");
        cosCfg.setRegion("ap-guangzhou");
        cosCfg.setBucket("bucket-1");
        props.setCos(cosCfg);
        StorageProperties.OssConfig ossCfg = new StorageProperties.OssConfig();
        ossCfg.setSecretId("id");
        ossCfg.setSecretKey("key");
        ossCfg.setRegion("cn-hangzhou");
        ossCfg.setBaseUrl("https://oss-cn-hangzhou.aliyuncs.com");
        ossCfg.setBucket("bucket-2");
        props.setOss(ossCfg);

        CosStorageService cos = new CosStorageService(props);
        COSClient cosClient = mock(COSClient.class);
        ReflectionTestUtils.setField(cos, "cosClient", cosClient);

        ObjectMetadata meta = new ObjectMetadata();
        meta.setContentLength(1234L);
        when(cosClient.getObjectMetadata("bucket-1", "ok")).thenReturn(meta);
        assertThat(cos.findContentLength("ok")).hasValue(1234L);

        CosServiceException notFound = new CosServiceException("404");
        notFound.setStatusCode(404);
        when(cosClient.getObjectMetadata("bucket-1", "missing")).thenThrow(notFound);
        assertThat(cos.findContentLength("missing")).isEmpty();

        CosServiceException serverErr = new CosServiceException("500");
        serverErr.setStatusCode(500);
        when(cosClient.getObjectMetadata("bucket-1", "err")).thenThrow(serverErr);
        assertThatThrownBy(() -> cos.findContentLength("err")).isSameAs(serverErr);

        OssStorageService oss = new OssStorageService(props);
        COSClient ossClient = mock(COSClient.class);
        ReflectionTestUtils.setField(oss, "cosClient", ossClient);
        when(ossClient.getObjectMetadata("bucket-2", "ok")).thenReturn(meta);
        assertThat(oss.findContentLength("ok")).hasValue(1234L);
        when(ossClient.getObjectMetadata("bucket-2", "missing")).thenThrow(notFound);
        assertThat(oss.findContentLength("missing")).isEmpty();
        when(ossClient.getObjectMetadata("bucket-2", "err")).thenThrow(serverErr);
        assertThatThrownBy(() -> oss.findContentLength("err")).isSameAs(serverErr);
    }
}
