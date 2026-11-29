package online.longlian.app.infra.storage;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.qcloud.cos.COSClient;
import com.qcloud.cos.exception.CosServiceException;
import com.qcloud.cos.model.ObjectMetadata;
import online.longlian.app.common.properties.StorageProperties;
import online.longlian.app.mapper.ResourceMapper;
import online.longlian.app.pojo.bo.common.ActivatedResourceResultBO;
import online.longlian.app.pojo.entity.Resource;
import online.longlian.common.enumeration.FileProcessStatus;
import online.longlian.common.enumeration.StorageType;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.OptionalLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StorageCoverageTest {

    @Mock
    private ResourceMapper resourceMapper;
    @Mock
    private StorageServiceFactory storageFactory;
    @Mock
    private StorageService storageService;
    @Mock
    private CdnUrlSigner cdnUrlSigner;
    @Mock
    private LocalFileUrlSigner localFileUrlSigner;

    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-11-29T10:00:00Z"), ZoneOffset.UTC);

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Resource.class);
    }

    @Test
    void nullStorageAndResizePresetAndDeprecationEdgeCases() {
        NullStorageService nullStorage = new NullStorageService();
        assertThat(nullStorage.getResourceReadUrl("k", "a.txt")).isEmpty();
        assertThat(nullStorage.findContentLength("k")).isEmpty();

        assertThat(ImageResizePreset.AVATAR.getParam()).isNotBlank();

        ResourceDeprecationService deprecationService = new ResourceDeprecationService(resourceMapper);
        assertThat(deprecationService.deprecatedIds(null)).isEmpty();
        assertThat(deprecationService.deprecatedIds(List.of())).isEmpty();
    }

    @Test
    void cosAndOssFindContentLengthCoversSuccess404AndOtherErrors() {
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

    @Test
    void resourceServiceSignActivatedCoversCdnDisabledAndEnabled() {
        StorageProperties props = new StorageProperties();
        ResourceService service = new ResourceService(
                resourceMapper, storageFactory, cdnUrlSigner, localFileUrlSigner, props, fixedClock);

        ActivatedResourceResultBO item = new ActivatedResourceResultBO(
                10L, "doc.pdf", 512L, "application/pdf", StorageType.COS, "task_submit/10.pdf", 1L);

        // CDN disabled -> IllegalStateException
        assertThatThrownBy(() -> service.signActivated(List.of(item)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CDN");

        // CDN enabled -> signed map
        StorageProperties.CdnConfig cdnCfg = new StorageProperties.CdnConfig();
        cdnCfg.setEnabled(true);
        cdnCfg.setUrlPrefix("https://cdn.example.com");
        cdnCfg.setAuthKey("secret");
        cdnCfg.setAuthTtlSeconds(300L);
        props.setCdn(cdnCfg);
        when(cdnUrlSigner.sign(eq("task_submit/10.pdf"), any(Long.class)))
                .thenReturn("https://cdn.example.com/task_submit/10.pdf?sign=1");

        var result = service.signActivated(List.of(item));
        assertThat(result).containsKey(10L);
        assertThat(result.get(10L).readUrl()).isEqualTo("https://cdn.example.com/task_submit/10.pdf?sign=1");
    }

    @Test
    void unboundResourceCleanupReconcileSizeCoversAllBranches() {
        StorageProperties props = new StorageProperties();
        props.setPresignedUrlTtlSeconds(600);
        UnboundResourceCleanupService cleanup = new UnboundResourceCleanupService(
                resourceMapper, storageFactory, props);

        LocalDateTime now = LocalDateTime.of(2026, 11, 29, 12, 0);

        // 1. uploadStillOpen -> touchSizeChecked
        Resource fresh = Resource.builder()
                .id(1L).storageType(StorageType.COS).storageKey("k1")
                .processStatus(FileProcessStatus.Pending)
                .createdAt(now.minusSeconds(100)).build();
        // 2. findContentLength throws -> catch + touchSizeChecked
        Resource failing = Resource.builder()
                .id(2L).storageType(StorageType.COS).storageKey("k2")
                .createdAt(now.minusHours(2)).build();
        // 3. missing object with bizId == null -> missingIsExpected returns true
        Resource missingUnbound = Resource.builder()
                .id(3L).storageType(StorageType.COS).storageKey("k3")
                .bizId(null).processStatus(FileProcessStatus.Activated)
                .createdAt(now.minusHours(2)).build();
        // 4. observed size clears "对象不存在" cleanupError
        Resource recovered = Resource.builder()
                .id(4L).storageType(StorageType.COS).storageKey("k4")
                .fileSize(10L).cleanupError("对象不存在")
                .createdAt(now.minusHours(2)).build();

        when(storageFactory.get(StorageType.COS)).thenReturn(storageService);
        when(storageService.findContentLength("k2")).thenThrow(new RuntimeException("network"));
        when(storageService.findContentLength("k3")).thenReturn(OptionalLong.empty());
        when(storageService.findContentLength("k4")).thenReturn(OptionalLong.of(20L));

        when(resourceMapper.selectList(any())).thenReturn(
                List.of(),
                List.of(),
                List.of(fresh, failing, missingUnbound, recovered));

        cleanup.cleanup(now);
        verify(resourceMapper, org.mockito.Mockito.atLeast(4)).update(isNull(), any());
    }

    @Test
    void localStorageFindContentLengthWrapsIoException(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir) throws Exception {
        java.nio.file.Path file = tempDir.resolve("a.txt");
        java.nio.file.Files.writeString(file, "hi");

        StorageProperties props = new StorageProperties();
        StorageProperties.LocalConfig localCfg = new StorageProperties.LocalConfig();
        localCfg.setDirectory(tempDir.toString());
        props.setLocal(localCfg);

        online.longlian.app.common.properties.LonglianProperties longlianProps =
                new online.longlian.app.common.properties.LonglianProperties();
        LocalStorageService spy = org.mockito.Mockito.spy(
                new LocalStorageService(props, longlianProps, localFileUrlSigner));
        org.mockito.Mockito.doThrow(new java.io.IOException("disk error")).when(spy).fileSize(any());

        assertThatThrownBy(() -> spy.findContentLength("a.txt"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("本地文件大小读取失败");
    }
}
