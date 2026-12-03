package online.longlian.app.infra.storage;

import com.qcloud.cos.COSClient;
import com.qcloud.cos.exception.CosServiceException;
import com.qcloud.cos.model.ObjectMetadata;
import online.longlian.app.mapper.ResourceMapper;
import online.longlian.common.enumeration.StorageType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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

    @ParameterizedTest
    @EnumSource(value = StorageType.class, names = {"COS", "OSS"})
    void shouldHandleSuccess404AndServerErrorOnFindContentLength(StorageType storageType) {
        String bucket = storageType == StorageType.COS ? "bucket-1" : "bucket-2";
        COSClient client = mock(COSClient.class);
        CosStorageService storage = new CosStorageService(storageType, bucket, 300L, client);

        assertThat(storage.getStorageType()).isEqualTo(storageType);

        ObjectMetadata meta = new ObjectMetadata();
        meta.setContentLength(1234L);
        when(client.getObjectMetadata(bucket, "ok")).thenReturn(meta);
        assertThat(storage.findContentLength("ok")).hasValue(1234L);

        CosServiceException notFound = new CosServiceException("404");
        notFound.setStatusCode(404);
        when(client.getObjectMetadata(bucket, "missing")).thenThrow(notFound);
        assertThat(storage.findContentLength("missing")).isEmpty();

        CosServiceException serverErr = new CosServiceException("500");
        serverErr.setStatusCode(500);
        when(client.getObjectMetadata(bucket, "err")).thenThrow(serverErr);
        assertThatThrownBy(() -> storage.findContentLength("err")).isSameAs(serverErr);
    }
}
