package online.longlian.app.infra.storage;

import com.qcloud.cos.COSClient;
import com.qcloud.cos.exception.CosServiceException;
import com.qcloud.cos.internal.RequestXmlFactory;
import com.qcloud.cos.model.AbortMultipartUploadRequest;
import com.qcloud.cos.model.CompleteMultipartUploadRequest;
import com.qcloud.cos.model.GeneratePresignedUrlRequest;
import com.qcloud.cos.model.InitiateMultipartUploadRequest;
import com.qcloud.cos.model.InitiateMultipartUploadResult;
import com.qcloud.cos.model.ObjectMetadata;
import online.longlian.app.mapper.ResourceMapper;
import online.longlian.app.pojo.bo.common.MultipartCompletedPartBO;
import online.longlian.common.enumeration.StorageType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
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
        assertThatThrownBy(() -> nullStorage.initiateMultipartUpload("k", "inline", "image/png"))
                .isInstanceOf(UnsupportedOperationException.class);
        StorageService legacyMultipartStorage = new NullStorageService() {
            @Override
            public String initiateMultipartUpload(String key, String contentDisposition) {
                return "legacy:" + key + ":" + contentDisposition;
            }
        };
        assertThat(legacyMultipartStorage.initiateMultipartUpload("k", "inline", "image/png"))
                .isEqualTo("legacy:k:inline");

        assertThat(ImageResizePreset.AVATAR.getParam()).isNotBlank();

        ResourceDeprecationService deprecationService = new ResourceDeprecationService(
                resourceMapper, mock(ResourceReadMetadataCache.class));
        assertThat(deprecationService.deprecatedIds(null)).isEmpty();
        assertThat(deprecationService.deprecatedIds(List.of())).isEmpty();
    }

    @Test
    void shouldHandleSuccess404AndServerErrorOnFindContentLength() {
        String bucket = "bucket-1";
        COSClient client = mock(COSClient.class);
        CosStorageService storage = new CosStorageService(bucket, 300L, client);

        assertThat(storage.getStorageType()).isEqualTo(StorageType.COS);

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

    @Test
    void shouldSupportCosMultipartLifecycle() throws Exception {
        String bucket = "bucket-1";
        COSClient client = mock(COSClient.class);
        CosStorageService storage = new CosStorageService(bucket, 300L, client);

        assertThat(storage.supportsMultipart()).isTrue();

        InitiateMultipartUploadResult initResult = new InitiateMultipartUploadResult();
        initResult.setUploadId("upload-123");
        when(client.initiateMultipartUpload(any(InitiateMultipartUploadRequest.class))).thenReturn(initResult);

        String uploadId = storage.initiateMultipartUpload("task_submit/1.zip", "attachment; filename=\"a.zip\"", "application/zip");
        assertThat(uploadId).isEqualTo("upload-123");
        ArgumentCaptor<InitiateMultipartUploadRequest> initCaptor =
                ArgumentCaptor.forClass(InitiateMultipartUploadRequest.class);
        verify(client).initiateMultipartUpload(initCaptor.capture());
        assertThat(initCaptor.getValue().getObjectMetadata().getContentDisposition())
                .isEqualTo("attachment; filename=\"a.zip\"");
        assertThat(initCaptor.getValue().getObjectMetadata().getContentType())
                .isEqualTo("application/zip");

        when(client.generatePresignedUrl(any(GeneratePresignedUrlRequest.class)))
                .thenReturn(URI.create("https://cos.example.com/task_submit/1.zip?partNumber=2&uploadId=upload-123").toURL());
        String partUrl = storage.generatePresignedPartUploadUrl("task_submit/1.zip", "upload-123", 2, 7200L);
        assertThat(partUrl).contains("partNumber=2").contains("uploadId=upload-123");
        ArgumentCaptor<GeneratePresignedUrlRequest> signCaptor =
                ArgumentCaptor.forClass(GeneratePresignedUrlRequest.class);
        verify(client).generatePresignedUrl(signCaptor.capture());
        assertThat(signCaptor.getValue().getRequestParameters())
                .containsEntry("partNumber", "2")
                .containsEntry("uploadId", "upload-123");

        storage.completeMultipartUpload("task_submit/1.zip", "upload-123", List.of(
                new MultipartCompletedPartBO(3, "\"e3\""),
                new MultipartCompletedPartBO(1, "\"e1\""),
                new MultipartCompletedPartBO(2, "\"e2\"")));
        ArgumentCaptor<CompleteMultipartUploadRequest> completeCaptor =
                ArgumentCaptor.forClass(CompleteMultipartUploadRequest.class);
        verify(client).completeMultipartUpload(completeCaptor.capture());
        assertThat(completeCaptor.getValue().getPartETags())
                .extracting("partNumber", "eTag")
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, "\"e1\""),
                        org.assertj.core.groups.Tuple.tuple(2, "\"e2\""),
                        org.assertj.core.groups.Tuple.tuple(3, "\"e3\""));
        // 验证传入 COS SDK 的 partETags 为可变列表，支持 RequestXmlFactory.convertToXmlByteArray 原地 Collections.sort
        String completeXml = new String(
                RequestXmlFactory.convertToXmlByteArray(completeCaptor.getValue().getPartETags()),
                StandardCharsets.UTF_8);
        assertThat(completeXml)
                .contains("<PartNumber>1</PartNumber>")
                .contains("<PartNumber>2</PartNumber>")
                .contains("<PartNumber>3</PartNumber>");

        // 正常中止
        storage.abortMultipartUpload("task_submit/1.zip", "upload-123");

        CosServiceException notFound = new CosServiceException("NoSuchUpload");
        notFound.setStatusCode(404);
        doThrow(notFound).when(client).abortMultipartUpload(any(AbortMultipartUploadRequest.class));
        storage.abortMultipartUpload("task_submit/1.zip", "upload-123");

        CosServiceException serverErr = new CosServiceException("500");
        serverErr.setStatusCode(500);
        doThrow(serverErr).when(client).abortMultipartUpload(any(AbortMultipartUploadRequest.class));
        assertThatThrownBy(() -> storage.abortMultipartUpload("task_submit/1.zip", "upload-123"))
                .isSameAs(serverErr);

        // 无 Content-Disposition 时也应正常初始化
        assertThat(storage.initiateMultipartUpload("cover/1.png", null)).isEqualTo("upload-123");

        // 默认 StorageService 实现应拒绝分块调用
        NullStorageService nullStorage = new NullStorageService();
        assertThat(nullStorage.supportsMultipart()).isFalse();
        assertThatThrownBy(() -> nullStorage.initiateMultipartUpload("k", null))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> nullStorage.generatePresignedPartUploadUrl("k", "u", 1, 60L))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> nullStorage.completeMultipartUpload("k", "u", List.of()))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> nullStorage.abortMultipartUpload("k", "u"))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
