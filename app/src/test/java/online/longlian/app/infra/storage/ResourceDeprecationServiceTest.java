package online.longlian.app.infra.storage;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import online.longlian.app.common.constants.PatternConstants;
import online.longlian.app.mapper.ResourceMapper;
import online.longlian.app.pojo.entity.Resource;
import online.longlian.common.enumeration.FileProcessStatus;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class ResourceDeprecationServiceTest {

    @Mock
    private ResourceMapper resourceMapper;
    @Mock
    private ResourceReadMetadataCache resourceReadMetadataCache;

    private ResourceDeprecationService service;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Resource.class);
        service = new ResourceDeprecationService(resourceMapper, resourceReadMetadataCache);
    }

    @Test
    void supportedBizTypesShouldCoverAllRegisteredFileBizTypes() {
        Set<String> declaredBizTypes = Set.of(PatternConstants.FILE_BIZ_TYPE_PATTERN.split("\\|"));
        assertThat(ResourceDeprecationService.SUPPORTED_BIZ_TYPES)
                .containsExactlyInAnyOrderElementsOf(declaredBizTypes);
    }

    @Test
    void deprecateUnreferenced_batchesEachSupportedBizTypeIntoOneUpdatePerGroup() {
        LocalDateTime executeTime = LocalDateTime.of(2026, 11, 7, 3, 4, 5);
        int activated = FileProcessStatus.Activated.getCode();
        int deprecated = FileProcessStatus.Deprecated.getCode();
        when(resourceMapper.selectList(any())).thenReturn(List.of(
                resource(1L, "cover", 10L, 1L),
                resource(2L, "thumbnail", 11L, 1L),
                resource(3L, "avatar", 12L, 1L),
                resource(4L, "project_attachment", 13L, 1L),
                resource(5L, "site_icon", 14L, 1L),
                resource(6L, "task_submit", 15L, 1L)));

        service.deprecateUnreferenced(executeTime);

        verify(resourceMapper).deprecateUnreferencedProjectMedia(List.of(1L, 2L), executeTime, activated, deprecated);
        verify(resourceMapper).deprecateUnreferencedAvatar(List.of(3L), executeTime, activated, deprecated);
        verify(resourceMapper).deprecateUnreferencedProjectAttachment(List.of(4L), executeTime, activated, deprecated);
        verify(resourceMapper).deprecateUnreferencedSiteIcon(List.of(5L), executeTime, activated, deprecated);
        verify(resourceMapper).deprecateUnreferencedTaskSubmit(List.of(6L), executeTime, activated, deprecated);
        ArgumentCaptor<Wrapper<Resource>> query = ArgumentCaptor.forClass(Wrapper.class);
        verify(resourceMapper).selectList(query.capture());
        assertThat(query.getAllValues().get(0).getSqlSegment()).contains("process_status", "LIMIT");
    }

    @Test
    void deprecateUnreferenced_skipsInvalidOrUnknownBizTypeWithWarnLog(CapturedOutput output) {
        LocalDateTime executeTime = LocalDateTime.of(2026, 11, 7, 3, 4, 5);
        when(resourceMapper.selectList(any())).thenReturn(List.of(
                resource(1L, null, 10L, 1L),
                resource(2L, "cover", null, 1L),
                resource(3L, "cover", 0L, 1L),
                resource(4L, "cover", -1L, 1L),
                resource(5L, "unknown_type", 10L, 1L)));

        service.deprecateUnreferenced(executeTime);

        verify(resourceMapper, never()).deprecateUnreferencedProjectMedia(anyList(), any(), anyInt(), anyInt());
        verify(resourceMapper, never()).deprecateUnreferencedAvatar(anyList(), any(), anyInt(), anyInt());
        verify(resourceMapper, never()).deprecateUnreferencedProjectAttachment(anyList(), any(), anyInt(), anyInt());
        verify(resourceMapper, never()).deprecateUnreferencedSiteIcon(anyList(), any(), anyInt(), anyInt());
        verify(resourceMapper, never()).deprecateUnreferencedTaskSubmit(anyList(), any(), anyInt(), anyInt());
        verifyNoInteractions(resourceReadMetadataCache);
        assertThat(output)
                .contains("跳过异常已激活资源的弃置检查: id=1")
                .contains("跳过异常已激活资源的弃置检查: id=2")
                .contains("跳过异常已激活资源的弃置检查: id=3")
                .contains("跳过异常已激活资源的弃置检查: id=4")
                .contains("跳过未登记业务类型的资源弃置检查: id=5, bizType=unknown_type, bizId=10");
    }

    @Test
    void deprecateUnreferenced_scansPastAFullBatchWithOneUpdatePerBatch() {
        List<Resource> firstPage = new ArrayList<>();
        for (long id = 1; id <= 100; id++) {
            firstPage.add(resource(id));
        }
        when(resourceMapper.selectList(any())).thenReturn(firstPage, List.of(resource(101L)));

        service.deprecateUnreferenced(LocalDateTime.of(2026, 11, 7, 0, 0));

        verify(resourceMapper, times(2)).deprecateUnreferencedProjectMedia(
                anyList(), any(), anyInt(), anyInt());
        verify(resourceMapper, times(2)).selectList(any());
    }

    @Test
    void deprecateUnreferenced_staysSilentWhenNothingDeprecated(CapturedOutput output) {
        when(resourceMapper.selectList(any())).thenReturn(List.of());

        service.deprecateUnreferenced(LocalDateTime.of(2026, 11, 7, 0, 0));

        verify(resourceMapper, never()).deprecateUnreferencedProjectMedia(
                anyList(), any(), anyInt(), anyInt());
        assertThat(output).doesNotContain("资源弃置");
    }

    @Test
    void deprecateUnreferenced_logsAndEvictsOnlyResourcesThatWereDeprecated(CapturedOutput output) {
        LocalDateTime executeTime = LocalDateTime.of(2026, 11, 7, 3, 4, 5);
        when(resourceMapper.selectList(any())).thenReturn(
                List.of(
                        resource(4L, "cover", 20L, 1L),
                        resource(5L, "cover", 21L, 1L),
                        resource(9L, "avatar", 3L, 1L)),
                List.of(Resource.builder().id(4L).build()));
        when(resourceMapper.deprecateUnreferencedProjectMedia(eq(List.of(4L, 5L)), eq(executeTime),
                anyInt(), anyInt())).thenReturn(1);
        when(resourceMapper.deprecateUnreferencedAvatar(eq(List.of(9L)), eq(executeTime),
                anyInt(), anyInt())).thenReturn(0);

        service.deprecateUnreferenced(executeTime);

        assertThat(output).contains("资源弃置: id=4, bizType=cover, bizId=20, orgId=1, executeTime=2026-11-07T03:04:05")
                .contains("资源弃置本轮完成: count=1, executeTime=2026-11-07T03:04:05")
                .doesNotContain("id=5")
                .doesNotContain("id=9");
        verify(resourceReadMetadataCache).evictAll(List.of(4L));
        verify(resourceMapper, times(2)).selectList(any());
    }

    @Test
    void deprecateTaskSubmitFile_evictsCacheOnlyAfterCommit() {
        LocalDateTime executeTime = LocalDateTime.of(2026, 11, 7, 3, 4, 5);
        when(resourceMapper.deprecateTaskSubmitFile(10L, 20L, 1L, executeTime,
                FileProcessStatus.Activated.getCode(), FileProcessStatus.Deprecated.getCode())).thenReturn(1);
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThat(service.deprecateTaskSubmitFile(10L, 20L, 1L, executeTime)).isTrue();
            verify(resourceReadMetadataCache, never()).evict(10L);

            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
            verify(resourceReadMetadataCache).evict(10L);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void deprecateTaskSubmitFile_doesNotEvictWhenStillReferenced() {
        LocalDateTime executeTime = LocalDateTime.of(2026, 11, 7, 3, 4, 5);
        when(resourceMapper.deprecateTaskSubmitFile(10L, 20L, 1L, executeTime,
                FileProcessStatus.Activated.getCode(), FileProcessStatus.Deprecated.getCode())).thenReturn(0);

        assertThat(service.deprecateTaskSubmitFile(10L, 20L, 1L, executeTime)).isFalse();
        verify(resourceReadMetadataCache, never()).evict(10L);
    }

    private Resource resource(long id) {
        return resource(id, "cover", id, 1L);
    }

    private Resource resource(long id, String bizType, Long bizId, long orgId) {
        return Resource.builder().id(id).bizType(bizType).bizId(bizId).orgId(orgId)
                .processStatus(FileProcessStatus.Activated).build();
    }
}
