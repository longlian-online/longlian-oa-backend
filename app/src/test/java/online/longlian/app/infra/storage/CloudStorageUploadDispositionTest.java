package online.longlian.app.infra.storage;

import online.longlian.app.common.properties.StorageProperties;
import online.longlian.app.pojo.bo.common.PresignedUploadUrlParamsBO;
import online.longlian.common.enumeration.StorageType;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

/** 离线断言 COS SDK 生成的预签名 URL 真实包含 disposition 头，保证前端 PUT 头被纳入签名与对象元数据。 */
class CloudStorageUploadDispositionTest {

    private CosStorageService createStorage(StorageType storageType) {
        StorageProperties.CosConfig config = storageType == StorageType.OSS
                ? new StorageProperties.OssConfig()
                : new StorageProperties.CosConfig();
        config.setBucket(storageType == StorageType.OSS ? "oss-bucket" : "cos-bucket");
        config.setRegion("ap-guangzhou");
        config.setSecretId("test-secret-id");
        config.setSecretKey("test-secret-key");
        return new CosStorageService(storageType, config, 120);
    }

    @ParameterizedTest
    @EnumSource(value = StorageType.class, names = {"COS", "OSS"})
    void shouldPutContentDispositionIntoSignedHeaderList(StorageType storageType) {
        CosStorageService storage = createStorage(storageType);
        try {
            String disposition = "attachment; filename=\"file.docx\"; filename*=UTF-8''%E6%88%91.docx";
            String uploadUrl = storage.generatePresignedUploadUrl(
                    new PresignedUploadUrlParamsBO("task_submit/1.docx", disposition)).getUploadUrl();

            // SDK 以 sign= 包裹预签名参数，头列表经 URL 编码呈现。
            assertThat(uploadUrl).contains("q-header-list%3Dcontent-disposition");
        } finally {
            storage.destroy();
        }
    }

    @ParameterizedTest
    @EnumSource(value = StorageType.class, names = {"COS", "OSS"})
    void shouldOmitHeaderListEntryWithoutDisposition(StorageType storageType) {
        CosStorageService storage = createStorage(storageType);
        try {
            String uploadUrl = storage.generatePresignedUploadUrl(
                    new PresignedUploadUrlParamsBO("avatar/1.png", null)).getUploadUrl();

            assertThat(uploadUrl).doesNotContain("content-disposition");
        } finally {
            storage.destroy();
        }
    }
}
