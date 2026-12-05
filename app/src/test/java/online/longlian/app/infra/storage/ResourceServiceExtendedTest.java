package online.longlian.app.infra.storage;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.properties.StorageProperties;
import online.longlian.app.mapper.ResourceMapper;
import online.longlian.app.pojo.bo.common.ActivatedResourceResultBO;
import online.longlian.app.pojo.bo.common.ActivatedResourceReadResultBO;
import online.longlian.app.pojo.bo.common.ResourceCreateParamsBO;
import online.longlian.app.pojo.bo.common.ResourceBindParamsBO;
import online.longlian.app.pojo.bo.common.ResourceReadUrlGetResultBO;
import online.longlian.app.pojo.bo.common.ResourceProbeParamsBO;
import online.longlian.app.pojo.entity.Resource;
import online.longlian.common.enumeration.FileProcessStatus;
import online.longlian.common.enumeration.StorageType;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ResourceServiceExtendedTest {
    private static final Clock CLOCK = Clock.fixed(Instant.ofEpochSecond(1721029907L), ZoneOffset.UTC);


    @Mock
    private ResourceMapper resourceMapper;
    @Mock
    private StorageServiceFactory storageFactory;
    @Mock
    private StorageService storageService;
    @Mock
    private ResourceReadMetadataCache resourceReadMetadataCache;

    private ResourceService resourceService;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Resource.class);
        StorageProperties props = new StorageProperties();
        props.setType(StorageType.COS);
        props.setCos(new StorageProperties.CosConfig());
        StorageProperties.CdnConfig cdn = new StorageProperties.CdnConfig();
        cdn.setEnabled(true);
        cdn.setUrlPrefix("https://cdn.example");
        cdn.setAuthKey("test-secret");
        props.setCdn(cdn);
        resourceService = new ResourceService(resourceMapper, storageFactory,
                new CdnUrlSigner("https://cdn.example", "test-secret", CLOCK),
                new LocalFileUrlSigner("test-local-signing-secret-32-bytes", props, CLOCK),
                props, CLOCK, resourceReadMetadataCache);
    }

    @Test
    void getResourceReadUrls_emptyList_returnsEmptyMap() {
        Map<Long, ResourceReadUrlGetResultBO> result = resourceService.getResourceReadUrls(Collections.emptyList());
        assertThat(result).isEmpty();
    }

    @Test
    void getResourceReadUrls_nullList_returnsEmptyMap() {
        Map<Long, ResourceReadUrlGetResultBO> result = resourceService.getResourceReadUrls(null);
        assertThat(result).isEmpty();
    }

    @Test
    void getResourceReadUrls_onlyNullElements_returnsEmptyWithoutQuery() {
        Map<Long, ResourceReadUrlGetResultBO> result = resourceService.getResourceReadUrls(
                Collections.singletonList(null));
        assertThat(result).isEmpty();
        verifyNoInteractions(resourceReadMetadataCache, resourceMapper);
    }

    @Test
    void getResourceReadUrls_fullCacheHit_skipsDatabaseQuery() {
        Resource cached = Resource.builder()
                .id(1L).storageKey("avatar/1.png").storageType(StorageType.COS).orgId(10L)
                .build();
        when(resourceReadMetadataCache.getAll(List.of(1L))).thenReturn(Map.of(1L, cached));

        Map<Long, ResourceReadUrlGetResultBO> result = resourceService.getResourceReadUrls(List.of(1L, 1L));

        assertThat(result).containsOnlyKeys(1L);
        assertThat(result.get(1L).getUrl())
                .matches("https://cdn.example/avatar/1.png\\?token=[0-9a-f]{32}&t=1721029680");
        verifyNoInteractions(resourceMapper);
        verify(resourceReadMetadataCache, never()).putAll(any());
    }

    @Test
    void getResourceReadUrls_partialCacheHit_queriesOnlyMissedIdsAndBackfillsCache() {
        Resource cached = Resource.builder()
                .id(1L).storageKey("avatar/1.png").storageType(StorageType.COS).orgId(10L)
                .build();
        Resource loaded = Resource.builder()
                .id(2L).storageKey("cover/2.png").storageType(StorageType.COS).orgId(10L)
                .build();
        when(resourceReadMetadataCache.getAll(List.of(1L, 2L))).thenReturn(Map.of(1L, cached));
        when(resourceMapper.selectList(any())).thenReturn(List.of(loaded));

        Map<Long, ResourceReadUrlGetResultBO> result = resourceService.getResourceReadUrls(List.of(1L, 2L));

        assertThat(result).containsOnlyKeys(1L, 2L);
        assertThat(result.get(1L).getKey()).isEqualTo("avatar/1.png");
        assertThat(result.get(2L).getKey()).isEqualTo("cover/2.png");
        verify(resourceReadMetadataCache).putAll(List.of(loaded));
    }

    @Test
    void getResourceReadUrls_withResources_returnsUrls() {
        Resource resource = Resource.builder()
                .id(1L).storageKey("avatar/1.png").storageType(StorageType.COS).orgId(10L)
                .build();
        when(resourceMapper.selectList(any())).thenReturn(List.of(resource));

        Map<Long, ResourceReadUrlGetResultBO> result = resourceService.getResourceReadUrls(List.of(1L));

        assertThat(result).containsKey(1L);
        assertThat(result.get(1L).getUrl())
                .matches("https://cdn.example/avatar/1.png\\?token=[0-9a-f]{32}&t=1721029680");
    }

    @Test
    void getResourceReadUrl_found_returnsUrl() {
        Resource resource = Resource.builder()
                .id(1L).storageKey("avatar/1.png").storageType(StorageType.COS).orgId(10L)
                .build();
        when(resourceMapper.selectList(any())).thenReturn(List.of(resource));

        String url = resourceService.getResourceReadUrl(1L);

        assertThat(url).matches("https://cdn.example/avatar/1.png\\?token=[0-9a-f]{32}&t=1721029680");
    }
    @Test
    void getResourceReadUrl_localResourceKeepsOriginProof() {
        Resource resource = Resource.builder()
                .id(1L).storageKey("avatar/1.png").storageType(StorageType.LOCAL).orgId(10L)
                .build();
        when(resourceMapper.selectList(any())).thenReturn(List.of(resource));

        assertThat(resourceService.getResourceReadUrl(1L))
                .matches("https://cdn.example/common/file/local\\?key=avatar/1.png"
                        + "&expires=1721029980&signature=[0-9a-f]{64}"
                        + "&token=[0-9a-f]{32}&t=1721029680");
    }

    /** 同一复用窗口的 COS 链接保持稳定，跨窗口才更新 Type D 时间戳。 */
    @Test
    void getResourceReadUrl_reusesCdnUrlWithinConfiguredWindow() {
        Resource resource = Resource.builder()
                .id(1L).storageKey("avatar/1.png").storageType(StorageType.COS).orgId(10L)
                .build();
        when(resourceMapper.selectList(any())).thenReturn(List.of(resource));

        String first = resourceServiceAt(1_000L).getResourceReadUrl(1L);
        String second = resourceServiceAt(1_100L).getResourceReadUrl(1L);
        String refreshed = resourceServiceAt(1_200L).getResourceReadUrl(1L);

        assertThat(first).isEqualTo(second).endsWith("&t=960");
        assertThat(refreshed).isNotEqualTo(first).endsWith("&t=1200");
    }

    /** LOCAL 的内层 HMAC 过期时间与 CDN 时间戳同窗，完整链接才能被浏览器复用。 */
    @Test
    void getResourceReadUrl_reusesCompleteLocalCdnUrlWithinConfiguredWindow() {
        Resource resource = Resource.builder()
                .id(1L).storageKey("avatar/1.png").storageType(StorageType.LOCAL).orgId(10L)
                .build();
        when(resourceMapper.selectList(any())).thenReturn(List.of(resource));

        String first = resourceServiceAt(1_000L).getResourceReadUrl(1L);
        String second = resourceServiceAt(1_100L).getResourceReadUrl(1L);
        String refreshed = resourceServiceAt(1_200L).getResourceReadUrl(1L);

        assertThat(first).isEqualTo(second).contains("expires=1260", "&t=960");
        assertThat(refreshed).isNotEqualTo(first).contains("expires=1500", "&t=1200");
    }

    /** 无剩余鉴权期的复用窗口会使新链接立即失效，必须在签发前拒绝。 */
    @Test
    void getResourceReadUrl_rejectsInvalidCdnReuseConfiguration() {
        StorageProperties props = new StorageProperties();
        StorageProperties.CdnConfig cdn = new StorageProperties.CdnConfig();
        cdn.setEnabled(true);
        cdn.setUrlPrefix("https://cdn.example");
        cdn.setAuthKey("test-secret");
        cdn.setAuthTtlSeconds(300);
        cdn.setUrlReusePercent(100);
        props.setCdn(cdn);
        Resource resource = Resource.builder()
                .id(1L).storageKey("avatar/1.png").storageType(StorageType.COS).orgId(10L)
                .build();
        when(resourceMapper.selectList(any())).thenReturn(List.of(resource));
        ResourceService invalidService = new ResourceService(resourceMapper, storageFactory,
                new CdnUrlSigner(cdn, CLOCK), new LocalFileUrlSigner("test-local-signing-secret-32-bytes", props, CLOCK),
                props, CLOCK, resourceReadMetadataCache);

        assertThatThrownBy(() -> invalidService.getResourceReadUrl(1L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("CDN 鉴权有效期和链接复用比例配置无效");
    }

    @Test
    void getResourceReadUrl_cdnDisabledUsesNativeStorageUrl() {
        StorageProperties props = new StorageProperties();
        props.setType(StorageType.COS);
        StorageProperties.CdnConfig cdn = new StorageProperties.CdnConfig();
        cdn.setEnabled(false);
        props.setCdn(cdn);
        resourceService = new ResourceService(resourceMapper, storageFactory,
                new CdnUrlSigner("https://cdn.example", "test-secret", CLOCK),
                new LocalFileUrlSigner("test-local-signing-secret-32-bytes", props, CLOCK),
                props, CLOCK, resourceReadMetadataCache);

        Resource resource = Resource.builder()
                .id(1L).storageKey("avatar/1.png").storageType(StorageType.COS).orgId(10L)
                .build();
        when(resourceMapper.selectList(any())).thenReturn(List.of(resource));
        when(storageFactory.get(StorageType.COS)).thenReturn(storageService);
        when(storageService.getResourceReadUrl("avatar/1.png")).thenReturn("https://cos.example/avatar/1.png?sign=native");

        assertThat(resourceService.getResourceReadUrl(1L))
                .isEqualTo("https://cos.example/avatar/1.png?sign=native");
    }


    @Test
    void getResourceReadUrl_notFound_throws() {
        when(resourceMapper.selectList(any())).thenReturn(Collections.emptyList());

        assertThatThrownBy(() -> resourceService.getResourceReadUrl(999L))
                .isInstanceOf(AppException.class);
    }

    @Test
    void bindBizResource_nullBizId_doesNothing() {
        resourceService.bindBizResource(ResourceBindParamsBO.builder().resourceId(1L).build());

        verify(resourceMapper, never()).update(any(), any());
    }

    @Test
    void bindBizResource_zeroResourceId_doesNothing() {
        resourceService.bindBizResource(ResourceBindParamsBO.builder().resourceId(0L).bizId(1L).build());

        verify(resourceMapper, never()).update(any(), any());
    }

    @Test
    void bindBizResource_updateFails_throws() {
        Resource pending = pendingResource(1L);
        when(resourceMapper.selectList(any())).thenReturn(List.of(pending));
        when(storageFactory.get(StorageType.COS)).thenReturn(storageService);
        when(resourceMapper.update(isNull(), any())).thenReturn(0);

        assertThatThrownBy(() -> resourceService.bindBizResource(ResourceBindParamsBO.builder()
                .resourceId(1L).bizType("avatar").bizId(2L).creatorId(1L).orgId(1L).build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("无权使用该文件");
    }

    /** 新头像绑定只接受未绑定的上传，不能抢占已有业务资源。 */
    @Test
    void shouldRejectAlreadyBoundUploadForSingleResource() {
        Resource bound = pendingResource(1L);
        bound.setBizId(2L);
        bound.setProcessStatus(FileProcessStatus.Uploaded);
        when(resourceMapper.selectList(any())).thenReturn(List.of(bound));

        assertThatThrownBy(() -> resourceService.bindBizResource(ResourceBindParamsBO.builder()
                .resourceId(1L).bizType("avatar").bizId(2L).creatorId(1L).orgId(1L).build()))
                .isInstanceOf(AppException.class);
        verify(resourceMapper, never()).update(isNull(), any());
        verifyNoInteractions(storageFactory);
    }

    @Test
    void bindBizResource_activationCompareAndSetFails_throws() {
        Resource uploaded = pendingResource(1L);
        uploaded.setProcessStatus(FileProcessStatus.Uploaded);
        when(resourceMapper.selectList(any())).thenReturn(List.of(uploaded));
        when(resourceMapper.update(isNull(), any())).thenReturn(0);

        assertThatThrownBy(() -> resourceService.bindBizResource(ResourceBindParamsBO.builder()
                .resourceId(1L).bizType("avatar").bizId(2L).creatorId(1L).orgId(1L).build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("无权使用该文件");
    }

    @Test
    void bindBizResource_activatesNewResource() {
        when(resourceMapper.selectList(any())).thenReturn(List.of(pendingResource(1L)));
        when(storageFactory.get(StorageType.COS)).thenReturn(storageService);
        when(resourceMapper.update(isNull(), any())).thenReturn(1, 1);

        resourceService.bindBizResource(ResourceBindParamsBO.builder()
                .resourceId(1L).bizType("avatar").bizId(2L).creatorId(1L).orgId(1L).build());

        verify(storageService).probe(new ResourceProbeParamsBO("avatar/1.png", 3L, "image/png"));
        verify(resourceMapper, times(2)).update(isNull(), any());
    }

    @Test
    void bindBizResource_doesNotDeprecatePreviousResource() {
        when(resourceMapper.selectList(any())).thenReturn(List.of(pendingResource(2L)));
        when(storageFactory.get(StorageType.COS)).thenReturn(storageService);
        when(resourceMapper.update(isNull(), any())).thenReturn(1, 1);

        resourceService.bindBizResource(ResourceBindParamsBO.builder()
                .resourceId(2L).bizType("avatar").bizId(3L).creatorId(1L).orgId(1L).build());

        verify(resourceMapper, times(2)).update(isNull(), any());
    }

    @Test
    void bindBizResource_alreadyActivatedResourceIsRejected() {
        Resource activated = pendingResource(1L);
        activated.setBizId(2L);
        activated.setProcessStatus(FileProcessStatus.Activated);
        when(resourceMapper.selectList(any())).thenReturn(List.of(activated));

        assertThatThrownBy(() -> resourceService.bindBizResource(ResourceBindParamsBO.builder()
                .resourceId(1L).bizType("avatar").bizId(2L).creatorId(9L).orgId(1L).build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("无权使用该文件");

        verify(resourceMapper, never()).update(isNull(), any());
        verifyNoInteractions(storageFactory);
    }

    @Test
    void bindBizResource_probeFailureKeepsPending() {
        when(resourceMapper.selectList(any())).thenReturn(List.of(pendingResource(2L)));
        when(storageFactory.get(StorageType.COS)).thenReturn(storageService);
        doThrow(new AppException(online.longlian.app.common.result.ResultCode.OPERATION_FAIL))
                .when(storageService).probe(any());

        assertThatThrownBy(() -> resourceService.bindBizResource(ResourceBindParamsBO.builder()
                .resourceId(2L).bizType("avatar").bizId(3L).creatorId(1L).orgId(1L).build()))
                .isInstanceOf(AppException.class);

        verify(storageService).probe(any());
        verify(resourceMapper, never()).update(isNull(), any());
    }

    @Test
    void bindBizResource_uploadedResourceActivatesWithoutAnotherProbe() {
        Resource uploaded = pendingResource(1L);
        uploaded.setProcessStatus(FileProcessStatus.Uploaded);
        when(resourceMapper.selectList(any())).thenReturn(List.of(uploaded));
        when(resourceMapper.update(isNull(), any())).thenReturn(1);

        resourceService.bindBizResource(ResourceBindParamsBO.builder()
                .resourceId(1L).bizType("avatar").bizId(2L).creatorId(1L).orgId(1L).build());

        verifyNoInteractions(storageFactory);
        verify(resourceMapper).update(isNull(), any());
    }

    @Test
    void bindBizResource_mismatchedBizType_isRejectedBeforeUpdate() {
        Resource pending = pendingResource(1L);
        pending.setBizType("cover");
        when(resourceMapper.selectList(any())).thenReturn(List.of(pending));

        assertThatThrownBy(() -> resourceService.bindBizResource(ResourceBindParamsBO.builder()
                .resourceId(1L).bizType("avatar").bizId(2L).creatorId(1L).orgId(1L).build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("无权使用该文件");

        verify(resourceMapper, never()).update(isNull(), any());
        verifyNoInteractions(storageFactory);
    }

    @Test
    void bindBizResource_zeroResourceIdWithBizId_doesNothing() {
        resourceService.bindBizResource(ResourceBindParamsBO.builder()
                .resourceId(0L).bizId(2L).orgId(1L).build());

        verify(resourceMapper, never()).update(isNull(), any());
    }

    @Test
    void shouldRejectAvatarWithNonImageMime() {
        ResourceCreateParamsBO params = new ResourceCreateParamsBO(
                1L, 10L, "avatar.txt", "txt", 3L, "text/plain", "avatar");

        assertThatThrownBy(() -> resourceService.create(params))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("只能上传图片");

        verifyNoInteractions(storageFactory, resourceMapper);
    }

    @Test
    void loadPending_found_returnsResource() {
        Resource pending = Resource.builder().id(1L).storageKey("file/1.png").fileSize(3L).build();
        when(resourceMapper.selectOne(any())).thenReturn(pending);

        assertThat(resourceService.loadPending("file/1.png")).isSameAs(pending);
    }

    @Test
    void loadPending_missing_throws() {
        when(resourceMapper.selectOne(any())).thenReturn(null);

        assertThatThrownBy(() -> resourceService.loadPending("file/1.png"))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("无权上传或文件已完成上传");
    }

    @Test
    void loadActivated_found_returnsResource() {
        Resource activated = Resource.builder().id(1L).storageKey("file/1.png").build();
        when(resourceMapper.selectOne(any())).thenReturn(activated);

        assertThat(resourceService.loadActivated("file/1.png")).isSameAs(activated);
    }

    @Test
    void loadActivated_missing_throws() {
        when(resourceMapper.selectOne(any())).thenReturn(null);

        assertThatThrownBy(() -> resourceService.loadActivated("missing.png"))
                .isInstanceOf(AppException.class);
    }

    @Test
    void getResourceReadUrl_taskSubmitWithoutCdn_requestsAttachmentUrl() {
        StorageProperties props = new StorageProperties();
        props.setType(StorageType.COS);
        ResourceService plain = new ResourceService(resourceMapper, storageFactory,
                new CdnUrlSigner("https://cdn.example", "test-secret", CLOCK),
                new LocalFileUrlSigner("test-local-signing-secret-32-bytes", props, CLOCK),
                props, CLOCK, resourceReadMetadataCache);
        Resource resource = Resource.builder()
                .id(1L).storageKey("task_submit/1.pdf").storageType(StorageType.COS).orgId(1L)
                .bizType("task_submit").fileName("brief.pdf").build();
        when(resourceMapper.selectList(any())).thenReturn(List.of(resource));
        when(storageFactory.get(StorageType.COS)).thenReturn(storageService);
        when(storageService.getResourceReadUrl(eq("task_submit/1.pdf"), any())).thenReturn("https://storage/brief.pdf");

        assertThat(plain.getResourceReadUrl(1L)).isEqualTo("https://storage/brief.pdf");
    }

    @Test
    void findActivated_emptyIds_returnsEmpty() {
        assertThat(resourceService.findActivated("cover", 1L, 1L, List.of())).isEmpty();
    }

    @Test
    void signActivated_empty_returnsEmpty() {
        assertThat(resourceService.signActivated(List.<ActivatedResourceResultBO>of())).isEmpty();
    }

    /** CDN 开启时按复用窗口时间戳签发下载链接，到期时间为鉴权期上限。 */
    @Test
    void signDownload_cdnEnabled_returnsCdnUrlAndExpiry() {
        ActivatedResourceResultBO resource = activatedResource(1L, StorageType.COS, "avatar/1.png", "企划说明.pdf");

        ActivatedResourceReadResultBO read = resourceService.signDownload(resource);

        assertThat(read.readUrl())
                .matches("https://cdn.example/avatar/1.png\\?token=[0-9a-f]{32}&t=1721029680");
        assertThat(read.expiresAt()).isEqualTo(1721029980L);
        assertThat(read.fileName()).isEqualTo("企划说明.pdf");
    }

    /** CDN 关闭时回退存储原生链接，并按预签名 TTL 给出到期时间。 */
    @Test
    void signDownload_cdnDisabled_returnsNativeUrlAndPresignedExpiry() {
        StorageProperties props = new StorageProperties();
        props.setType(StorageType.COS);
        StorageProperties.CdnConfig cdn = new StorageProperties.CdnConfig();
        cdn.setEnabled(false);
        props.setCdn(cdn);
        ResourceService plain = new ResourceService(resourceMapper, storageFactory,
                new CdnUrlSigner("https://cdn.example", "test-secret", CLOCK),
                new LocalFileUrlSigner("test-local-signing-secret-32-bytes", props, CLOCK),
                props, CLOCK, resourceReadMetadataCache);
        when(storageFactory.get(StorageType.COS)).thenReturn(storageService);
        when(storageService.getResourceReadUrl(eq("avatar/1.png"), any()))
                .thenReturn("https://cos.example/avatar/1.png?sign=native");

        ActivatedResourceReadResultBO read = plain.signDownload(
                activatedResource(1L, StorageType.COS, "avatar/1.png", "企划说明.pdf"));

        assertThat(read.readUrl()).isEqualTo("https://cos.example/avatar/1.png?sign=native");
        assertThat(read.expiresAt()).isEqualTo(1721029907L + 300);
        verify(storageService).getResourceReadUrl(eq("avatar/1.png"),
                argThat(value -> value.contains("attachment; filename=")));
    }

    @Test
    void isAttachmentBusiness_recognizesDownloadBusinessTypes() {
        assertThat(ResourceService.isAttachmentBusiness("task_submit")).isTrue();
        assertThat(ResourceService.isAttachmentBusiness("project_attachment")).isTrue();
        assertThat(ResourceService.isAttachmentBusiness("cover")).isFalse();
        assertThat(ResourceService.isAttachmentBusiness(null)).isFalse();
    }

    private ActivatedResourceResultBO activatedResource(Long id, StorageType storageType, String key, String fileName) {
        return new ActivatedResourceResultBO(id, fileName, 3L, "application/pdf", storageType, key, 1L);
    }

    @Test
    void bindBizResource_nullBizType_isRejected() {
        assertThatThrownBy(() -> resourceService.bindBizResource(ResourceBindParamsBO.builder()
                .resourceId(1L).bizId(2L).creatorId(1L).orgId(1L).build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("无权使用该文件");
    }

    private Resource pendingResource(Long id) {
        return Resource.builder().id(id).creatorId(1L).orgId(1L).storageKey("avatar/1.png")
                .storageType(StorageType.COS).fileSize(3L).fileMime("image/png").bizType("avatar").bizId(0L)
                .processStatus(FileProcessStatus.Pending).build();
    }

    private ResourceService resourceServiceAt(long epochSecond) {
        Clock clock = Clock.fixed(Instant.ofEpochSecond(epochSecond), ZoneOffset.UTC);
        StorageProperties props = new StorageProperties();
        props.setType(StorageType.COS);
        StorageProperties.CdnConfig cdn = new StorageProperties.CdnConfig();
        cdn.setEnabled(true);
        cdn.setUrlPrefix("https://cdn.example");
        cdn.setAuthKey("test-secret");
        props.setCdn(cdn);
        return new ResourceService(resourceMapper, storageFactory,
                new CdnUrlSigner(cdn, clock), new LocalFileUrlSigner("test-local-signing-secret-32-bytes", props, clock),
                props, clock, resourceReadMetadataCache);
    }
}
