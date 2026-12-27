package online.longlian.app.infra.storage;

import com.qcloud.cos.COSClient;
import com.qcloud.cos.model.COSObject;
import com.qcloud.cos.model.COSObjectInputStream;
import com.qcloud.cos.model.GeneratePresignedUrlRequest;
import com.qcloud.cos.model.GetObjectRequest;
import com.qcloud.cos.model.ObjectMetadata;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.pojo.bo.common.PresignedUploadUrlParamsBO;
import online.longlian.app.pojo.bo.common.ResourceProbeParamsBO;
import org.apache.http.client.methods.HttpRequestBase;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.DisposableBean;

import java.io.ByteArrayInputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CloudStorageServiceProbeTest {

    private static final ResourceProbeParamsBO PROBE = new ResourceProbeParamsBO("resource.png", 8L, "image/png");
    private static final byte[] PNG_MAGIC = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
    private static final long PRESIGNED_URL_TTL_SECONDS = 120;

    @Test
    void shouldGenerateCloudUploadAndReadUrls() throws Exception {
        URL signedUrl = new URL("https://cos.example/resource.png");
        for (CloudStorage cloud : cloudStorageServices()) {
            when(cloud.client().generatePresignedUrl(any(GeneratePresignedUrlRequest.class))).thenReturn(signedUrl);

            var upload = cloud.storage().generatePresignedUploadUrl(new PresignedUploadUrlParamsBO("resource.png", null));
            assertThat(upload.getUploadUrl()).isEqualTo(signedUrl.toString());
            assertThat(upload.getKey()).isEqualTo("resource.png");
            assertThat(cloud.storage().getResourceReadUrl("resource.png")).isEqualTo(signedUrl.toString());
            assertThat(cloud.storage().getResourceReadUrls(List.of("first.png", "second.png")))
                    .containsEntry("first.png", signedUrl.toString())
                    .containsEntry("second.png", signedUrl.toString());
        }
    }

    /** 上传预签名把原文件名 disposition 纳入签名，客户端必须携带同值头。 */
    @Test
    void shouldSignContentDispositionIntoUploadPresign() throws Exception {
        String disposition = "attachment; filename=\"file.docx\"; filename*=UTF-8''%E6%88%91.docx";
        URL signedUrl = new URL("https://cos.example/resource.docx");
        for (CloudStorage cloud : cloudStorageServices()) {
            when(cloud.client().generatePresignedUrl(any(GeneratePresignedUrlRequest.class))).thenReturn(signedUrl);

            var upload = cloud.storage().generatePresignedUploadUrl(
                    new PresignedUploadUrlParamsBO("task_submit/1.docx", disposition));

            assertThat(upload.getUploadUrl()).isEqualTo(signedUrl.toString());
            assertThat(upload.getContentDisposition()).isEqualTo(disposition);
            ArgumentCaptor<GeneratePresignedUrlRequest> request = ArgumentCaptor.forClass(GeneratePresignedUrlRequest.class);
            verify(cloud.client(), times(1)).generatePresignedUrl(request.capture());
            assertThat(request.getValue().getCustomRequestHeaders())
                    .containsEntry("Content-Disposition", disposition);
        }
    }

    /** 不带 disposition 的上传保持原有行为。 */
    @Test
    void shouldSkipContentDispositionWhenUploadParamsOmitIt() throws Exception {
        URL signedUrl = new URL("https://cos.example/resource.png");
        for (CloudStorage cloud : cloudStorageServices()) {
            when(cloud.client().generatePresignedUrl(any(GeneratePresignedUrlRequest.class))).thenReturn(signedUrl);

            var upload = cloud.storage().generatePresignedUploadUrl(new PresignedUploadUrlParamsBO("resource.png", null));

            assertThat(upload.getContentDisposition()).isNull();
            ArgumentCaptor<GeneratePresignedUrlRequest> request = ArgumentCaptor.forClass(GeneratePresignedUrlRequest.class);
            verify(cloud.client(), times(1)).generatePresignedUrl(request.capture());
            assertThat(request.getValue().getCustomRequestHeaders()).isNullOrEmpty();
        }
    }

    /** CDN 关闭链路读取时用原文件名覆盖响应头。 */
    @Test
    void shouldOverrideReadDispositionWithFileName() throws Exception {
        URL signedUrl = new URL("https://cos.example/resource.docx");
        for (CloudStorage cloud : cloudStorageServices()) {
            when(cloud.client().generatePresignedUrl(any(GeneratePresignedUrlRequest.class))).thenReturn(signedUrl);

            cloud.storage().getResourceReadUrl("resource.docx", "attachment; filename=\"file.docx\"");

            ArgumentCaptor<GeneratePresignedUrlRequest> request = ArgumentCaptor.forClass(GeneratePresignedUrlRequest.class);
            verify(cloud.client(), times(1)).generatePresignedUrl(request.capture());
            assertThat(request.getValue().getResponseHeaders().getContentDisposition())
                    .isEqualTo("attachment; filename=\"file.docx\"");
        }
    }

    /** 无文件名的读取保持原有行为，不写响应头覆盖。 */
    @Test
    void shouldKeepPlainReadUrlWithoutFileName() throws Exception {
        URL signedUrl = new URL("https://cos.example/resource.png");
        for (CloudStorage cloud : cloudStorageServices()) {
            when(cloud.client().generatePresignedUrl(any(GeneratePresignedUrlRequest.class))).thenReturn(signedUrl);

            cloud.storage().getResourceReadUrl("resource.png", null);

            ArgumentCaptor<GeneratePresignedUrlRequest> request = ArgumentCaptor.forClass(GeneratePresignedUrlRequest.class);
            verify(cloud.client(), times(1)).generatePresignedUrl(request.capture());
            assertThat(request.getValue().getResponseHeaders()).isNull();
        }
    }

    @Test
    void shouldUseConfiguredPresignedUrlTtlForUploads() throws Exception {
        Instant before = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        URL signedUrl = new URL("https://cdn.example/resource.png");
        for (CloudStorage cloud : cloudStorageServices()) {
            when(cloud.client().generatePresignedUrl(any(GeneratePresignedUrlRequest.class))).thenReturn(signedUrl);

            cloud.storage().generatePresignedUploadUrl(new PresignedUploadUrlParamsBO("resource.png", null));

            ArgumentCaptor<GeneratePresignedUrlRequest> request = ArgumentCaptor.forClass(GeneratePresignedUrlRequest.class);
            verify(cloud.client(), times(1)).generatePresignedUrl(request.capture());
            assertThat(request.getValue().getExpiration().toInstant())
                    .isBetween(before.plusSeconds(PRESIGNED_URL_TTL_SECONDS), Instant.now().plusSeconds(PRESIGNED_URL_TTL_SECONDS));
        }
    }

    @Test
    void shouldShutdownCloudClients() throws Exception {
        for (CloudStorage cloud : cloudStorageServices()) {
            ((DisposableBean) cloud.storage()).destroy();

            verify(cloud.client()).shutdown();
        }
    }

    @Test
    void shouldDeleteExactCloudObject() {
        for (CloudStorage cloud : cloudStorageServices()) {
            cloud.storage().delete("deprecated/avatar/1.png");

            verify(cloud.client()).deleteObject(cloud.bucket(), "deprecated/avatar/1.png");
        }
    }

    @Test
    void shouldAcceptCloudObjectsWithExpectedSizeMimeAndImageMagic() {
        for (CloudStorage cloud : cloudStorageServices()) {
            ObjectMetadata metadata = new ObjectMetadata();
            metadata.setContentLength(8L);
            metadata.setContentType("image/png");
            when(cloud.client().getObjectMetadata(cloud.bucket(), PROBE.storageKey())).thenReturn(metadata);
            COSObject cosObject = new COSObject();
            cosObject.setObjectContent(new COSObjectInputStream(
                    new ByteArrayInputStream(PNG_MAGIC), mock(HttpRequestBase.class)));
            when(cloud.client().getObject(any(GetObjectRequest.class))).thenReturn(cosObject);

            assertThatCode(() -> cloud.storage().probe(PROBE)).doesNotThrowAnyException();
        }
    }

    @Test
    void shouldRejectCloudObjectsWithMismatchedMimeOrSpoofedImagePayload() {
        for (CloudStorage cloud : cloudStorageServices()) {
            ObjectMetadata htmlMeta = new ObjectMetadata();
            htmlMeta.setContentLength(8L);
            htmlMeta.setContentType("text/html");
            when(cloud.client().getObjectMetadata(cloud.bucket(), PROBE.storageKey())).thenReturn(htmlMeta);

            assertThatThrownBy(() -> cloud.storage().probe(PROBE))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("文件未完成上传或内容不匹配");

            ObjectMetadata pngMeta = new ObjectMetadata();
            pngMeta.setContentLength(8L);
            pngMeta.setContentType("image/png; charset=binary");
            when(cloud.client().getObjectMetadata(cloud.bucket(), PROBE.storageKey())).thenReturn(pngMeta);
            COSObject fakeImage = new COSObject();
            fakeImage.setObjectContent(new COSObjectInputStream(
                    new ByteArrayInputStream("<script>".getBytes(StandardCharsets.UTF_8)), mock(HttpRequestBase.class)));
            when(cloud.client().getObject(any(GetObjectRequest.class))).thenReturn(fakeImage);

            assertThatThrownBy(() -> cloud.storage().probe(PROBE))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("文件内容不是有效图片");

            // Range GET 返回空对象或底层异常时按未完成上传拒绝
            when(cloud.client().getObject(any(GetObjectRequest.class))).thenReturn(null);
            assertThatThrownBy(() -> cloud.storage().probe(PROBE))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("文件未完成上传或内容不匹配");

            when(cloud.client().getObject(any(GetObjectRequest.class))).thenThrow(new IllegalStateException("io boom"));
            assertThatThrownBy(() -> cloud.storage().probe(PROBE))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("文件未完成上传或内容不匹配");

            // 期望大小为 0 字节的图片直接判为无效图片
            ObjectMetadata emptyImgMeta = new ObjectMetadata();
            emptyImgMeta.setContentLength(0L);
            emptyImgMeta.setContentType("image/png");
            when(cloud.client().getObjectMetadata(cloud.bucket(), PROBE.storageKey())).thenReturn(emptyImgMeta);
            assertThatThrownBy(() -> cloud.storage().probe(
                    new ResourceProbeParamsBO(PROBE.storageKey(), 0L, "image/png")))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("文件内容不是有效图片");

            // 空白 expectedMimeType 时仅校验大小，不做类型与图片魔数检查
            ObjectMetadata plainMeta = new ObjectMetadata();
            plainMeta.setContentLength(8L);
            when(cloud.client().getObjectMetadata(cloud.bucket(), PROBE.storageKey())).thenReturn(plainMeta);
            cloud.storage().probe(new ResourceProbeParamsBO(PROBE.storageKey(), 8L, "   "));
        }
    }

    @Test
    void shouldValidateAllSupportedImageMagicHeaders() {
        assertThat(CosStorageService.matchesImageMagic(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}, "image/jpeg")).isTrue();
        assertThat(CosStorageService.matchesImageMagic(PNG_MAGIC, "image/png")).isTrue();
        assertThat(CosStorageService.matchesImageMagic("GIF87a".getBytes(StandardCharsets.US_ASCII), "image/gif")).isTrue();
        assertThat(CosStorageService.matchesImageMagic("GIF89a".getBytes(StandardCharsets.US_ASCII), "image/gif")).isTrue();
        assertThat(CosStorageService.matchesImageMagic("RIFF1234WEBP".getBytes(StandardCharsets.US_ASCII), "image/webp")).isTrue();
        assertThat(CosStorageService.matchesImageMagic("BM00".getBytes(StandardCharsets.US_ASCII), "image/bmp")).isTrue();
        assertThat(CosStorageService.matchesImageMagic("0000ftypavif".getBytes(StandardCharsets.US_ASCII), "image/avif")).isTrue();
        assertThat(CosStorageService.matchesImageMagic("0000ftypavis".getBytes(StandardCharsets.US_ASCII), "image/avif")).isTrue();
        assertThat(CosStorageService.matchesImageMagic("0000ftypmif1".getBytes(StandardCharsets.US_ASCII), "image/avif")).isTrue();
        assertThat(CosStorageService.matchesImageMagic("0000xxxxavif".getBytes(StandardCharsets.US_ASCII), "image/avif")).isFalse();
        assertThat(CosStorageService.matchesImageMagic("0000ftypmp42".getBytes(StandardCharsets.US_ASCII), "image/avif")).isFalse();
        assertThat(CosStorageService.matchesImageMagic("<svg></svg>".getBytes(StandardCharsets.US_ASCII), "image/svg+xml")).isFalse();
        assertThat(CosStorageService.matchesImageMagic(new byte[]{0x01}, "image/png")).isFalse();
        assertThat(CosStorageService.matchesImageMagic(new byte[]{0x01, 0x02}, "image/png")).isFalse();
        assertThat(CosStorageService.matchesImageMagic("GIF".getBytes(StandardCharsets.US_ASCII), "image/gif")).isFalse();
        assertThat(CosStorageService.matchesImageMagic("RIFF1234".getBytes(StandardCharsets.US_ASCII), "image/webp")).isFalse();
        assertThat(CosStorageService.matchesImageMagic(null, "image/png")).isFalse();
    }

    @Test
    void shouldRejectCloudObjectsWithUnexpectedSize() {
        for (CloudStorage cloud : cloudStorageServices()) {
            ObjectMetadata metadata = new ObjectMetadata();
            metadata.setContentLength(2L);
            when(cloud.client().getObjectMetadata(cloud.bucket(), PROBE.storageKey())).thenReturn(metadata);

            assertThatThrownBy(() -> cloud.storage().probe(PROBE))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("文件未完成上传或内容不匹配");
        }
    }

    @Test
    void shouldRejectCloudProbeWhenObjectStoreFails() {
        for (CloudStorage cloud : cloudStorageServices()) {
            when(cloud.client().getObjectMetadata(cloud.bucket(), PROBE.storageKey()))
                    .thenThrow(new IllegalStateException("object store unavailable"));

            assertThatThrownBy(() -> cloud.storage().probe(PROBE))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("文件未完成上传或内容不匹配");
        }
    }

    private List<CloudStorage> cloudStorageServices() {
        COSClient cosClient = mock(COSClient.class);
        CosStorageService cosStorage = new CosStorageService(
                "cos-bucket", PRESIGNED_URL_TTL_SECONDS, cosClient);

        return List.of(
                new CloudStorage(cosStorage, cosClient, "cos-bucket")
        );
    }

    private record CloudStorage(StorageService storage, COSClient client, String bucket) {
    }
}
