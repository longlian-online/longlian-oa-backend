package online.longlian.app.infra.storage;

import online.longlian.app.common.properties.StorageProperties;
import online.longlian.app.pojo.bo.common.PresignedUploadUrlParamsBO;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 离线断言 COS SDK 生成的预签名 URL 真实包含 disposition 头，保证前端 PUT 头被纳入签名与对象元数据。 */
class CloudStorageUploadDispositionTest {

    private CosStorageService createStorage() {
        StorageProperties.CosConfig config = new StorageProperties.CosConfig();
        config.setBucket("cos-bucket");
        config.setRegion("ap-guangzhou");
        config.setSecretId("test-secret-id");
        config.setSecretKey("test-secret-key");
        return new CosStorageService(config, 120);
    }

    @Test
    void shouldPutContentDispositionContentTypeAndContentLengthIntoSignedHeaderList() {
        CosStorageService storage = createStorage();
        try {
            String disposition = "attachment; filename=\"file.docx\"; filename*=UTF-8''%E6%88%91.docx";
            String uploadUrl = storage.generatePresignedUploadUrl(
                    new PresignedUploadUrlParamsBO(
                            "task_submit/1.docx",
                            disposition,
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            1024L)).getUploadUrl();

            // SDK 以 sign= 包裹预签名参数，头列表经 URL 编码呈现。
            assertThat(uploadUrl)
                    .contains("content-disposition")
                    .contains("content-type")
                    .contains("content-length");
        } finally {
            storage.destroy();
        }
    }

    @Test
    void shouldOmitHeaderListEntryWithoutDisposition() {
        CosStorageService storage = createStorage();
        try {
            String uploadUrl = storage.generatePresignedUploadUrl(
                    new PresignedUploadUrlParamsBO("avatar/1.png", null, "image/png", 512L)).getUploadUrl();

            assertThat(uploadUrl)
                    .doesNotContain("content-disposition")
                    .contains("content-type")
                    .contains("content-length");
        } finally {
            storage.destroy();
        }
    }
}
