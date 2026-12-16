package online.longlian.app.usecase.workshop;

import online.longlian.app.common.enumeration.OrgPermission;
import online.longlian.app.common.enumeration.WorkshopBlockerScope;
import online.longlian.app.common.enumeration.WorkshopBlockerSortBy;
import online.longlian.app.common.enumeration.WorkshopBlockerType;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.ResourceReadUrlGetResultBO;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.TaskInstanceLatestRejectionBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerListParamsBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerNodeRowBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerPageResultBO;
import online.longlian.app.service.rbac.OrgRbacService;
import online.longlian.app.service.user.UserSummaryResolver;
import online.longlian.common.enumeration.TaskInstanceStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkshopBlockerServiceTest {

    @Mock
    private TaskInstanceMapper taskInstanceMapper;
    @Mock
    private OrgRbacService orgRbacService;
    @Mock
    private WorkshopProjectHandler workshopProjectHandler;
    @Mock
    private UserSummaryResolver userSummaryResolver;
    @Mock
    private ResourceService resourceService;

    private WorkshopBlockerService service;
    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-12-06T04:00:00Z"), ZoneOffset.ofHours(8));

    @BeforeEach
    void setUp() {
        service = new WorkshopBlockerService(
                taskInstanceMapper,
                orgRbacService,
                workshopProjectHandler,
                userSummaryResolver,
                resourceService,
                new WorkshopBlockerAssembler(),
                fixedClock);
    }

    @Test
    void shouldRejectOrgScopeWhenUserLacksPlanningOverridePermission() {
        when(orgRbacService.hasPermission(1L, 10L, OrgPermission.PLANNING_OVERRIDE)).thenReturn(false);

        WorkshopBlockerListParamsBO params = WorkshopBlockerListParamsBO.builder()
                .userId(10L)
                .orgId(1L)
                .scope(WorkshopBlockerScope.ORG)
                .blockerType(WorkshopBlockerType.ALL)
                .minStaleDays(0)
                .onlyRejected(false)
                .sortBy(WorkshopBlockerSortBy.STALE_DESC)
                .page(new PageParamsBO(1, 8))
                .build();

        assertThatThrownBy(() -> service.getWorkshopBlockers(params))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getCode())
                .isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());
        verifyNoInteractions(taskInstanceMapper, userSummaryResolver, resourceService);
    }

    @Test
    void shouldReturnEmptyWhenNoInProgressRowsFound() {
        when(orgRbacService.hasPermission(1L, 10L, OrgPermission.PLANNING_OVERRIDE)).thenReturn(false);
        when(workshopProjectHandler.resolveTypeId(1L, null)).thenReturn(null);
        when(taskInstanceMapper.selectWorkshopBlockerNodeRows(1L, 10L, null)).thenReturn(List.of());

        WorkshopBlockerPageResultBO result = service.getWorkshopBlockers(WorkshopBlockerListParamsBO.builder()
                .userId(10L)
                .orgId(1L)
                .scope(WorkshopBlockerScope.MINE)
                .blockerType(WorkshopBlockerType.ALL)
                .minStaleDays(0)
                .onlyRejected(false)
                .sortBy(WorkshopBlockerSortBy.STALE_DESC)
                .page(new PageParamsBO(1, 8))
                .build());

        assertThat(result.canViewOrg()).isFalse();
        assertThat(result.total()).isZero();
        assertThat(result.list()).isEmpty();
        verifyNoInteractions(userSummaryResolver, resourceService);
    }

    @Test
    void shouldValidateExplicitTypeIdWhenProvided() {
        when(orgRbacService.hasPermission(1L, 10L, OrgPermission.PLANNING_OVERRIDE)).thenReturn(false);
        when(workshopProjectHandler.requireEnabledTypeId(1L, 18L)).thenReturn(18L);
        when(taskInstanceMapper.selectWorkshopBlockerNodeRows(1L, 10L, 18L)).thenReturn(List.of());

        WorkshopBlockerPageResultBO result = service.getWorkshopBlockers(WorkshopBlockerListParamsBO.builder()
                .userId(10L)
                .orgId(1L)
                .scope(WorkshopBlockerScope.MINE)
                .typeId(18L)
                .blockerType(WorkshopBlockerType.ALL)
                .minStaleDays(0)
                .onlyRejected(false)
                .sortBy(WorkshopBlockerSortBy.STALE_DESC)
                .page(new PageParamsBO(1, 8))
                .build());

        assertThat(result.total()).isZero();
        verify(workshopProjectHandler).requireEnabledTypeId(1L, 18L);
    }

    @Test
    void shouldQueryOrgScopeAndResolveThumbnailFallbackAndRejections() {
        LocalDateTime now = LocalDateTime.now(fixedClock);
        when(orgRbacService.hasPermission(1L, 1L, OrgPermission.PLANNING_OVERRIDE)).thenReturn(true);
        when(workshopProjectHandler.resolveTypeId(1L, "漫画")).thenReturn(5L);

        WorkshopBlockerNodeRowBO row = WorkshopBlockerNodeRowBO.builder()
                .projectId(101L)
                .projectTitle("星尘旅社")
                .typeName("漫画")
                .coverFileId(88L)
                .thumbnailFileId(null)
                .leaderId(2L)
                .itemId(501L)
                .itemTitle("第 1 话")
                .nodeId(1001L)
                .nodeName("翻译")
                .sort(1)
                .parallelSort(1)
                .instanceId(2001L)
                .status(TaskInstanceStatus.CLAIMED)
                .assigneeId(3L)
                .claimedAt(now.minusDays(6))
                .createdAt(now.minusDays(7))
                .updatedAt(now.minusDays(6))
                .build();
        when(taskInstanceMapper.selectWorkshopBlockerNodeRows(1L, null, 5L)).thenReturn(List.of(row));
        when(taskInstanceMapper.selectLatestRejectedAtByInstanceIds(List.of(2001L)))
                .thenReturn(List.of(new TaskInstanceLatestRejectionBO(2001L, now.minusDays(4))));
        when(userSummaryResolver.resolveByIds(anyCollection())).thenReturn(Map.of(
                2L, new UserSummaryBO(2L, "leader", "林栖", null, null, null),
                3L, new UserSummaryBO(3L, "worker", "阿橘", null, null, "https://cdn/avatar3.png")
        ));
        when(resourceService.getResourceReadUrls(List.of(88L))).thenReturn(Map.of(
                88L, new ResourceReadUrlGetResultBO("https://cdn/cover88.png", 1L, "cover/88.png")
        ));

        WorkshopBlockerPageResultBO result = service.getWorkshopBlockers(WorkshopBlockerListParamsBO.builder()
                .userId(1L)
                .orgId(1L)
                .scope(WorkshopBlockerScope.ORG)
                .blockerType(WorkshopBlockerType.ALL)
                .minStaleDays(0)
                .onlyRejected(false)
                .projectType("漫画")
                .sortBy(WorkshopBlockerSortBy.STALE_DESC)
                .page(new PageParamsBO(1, 8))
                .build());

        assertThat(result.canViewOrg()).isTrue();
        assertThat(result.total()).isEqualTo(1L);
        assertThat(result.list()).singleElement().satisfies(project -> {
            assertThat(project.thumbnailUrl()).isEqualTo("https://cdn/cover88.png?eo-img.resize=w/144/h/144");
            assertThat(project.leaderNickname()).isEqualTo("林栖");
            assertThat(project.items().get(0).slots().get(0).staleDays()).isEqualTo(4);
            assertThat(project.items().get(0).slots().get(0).wasRejected()).isTrue();
        });
        verify(taskInstanceMapper).selectWorkshopBlockerNodeRows(1L, null, 5L);
    }

    @Test
    void shouldHandleCompletedOnlyRowsWithThumbnailAndMissingUsers() {
        LocalDateTime now = LocalDateTime.now(fixedClock);
        when(orgRbacService.hasPermission(1L, 1L, OrgPermission.PLANNING_OVERRIDE)).thenReturn(true);
        when(workshopProjectHandler.resolveTypeId(1L, null)).thenReturn(null);

        WorkshopBlockerNodeRowBO row = WorkshopBlockerNodeRowBO.builder()
                .projectId(102L)
                .projectTitle("雨夜书店")
                .typeName("轻小说")
                .thumbnailFileId(99L)
                .coverFileId(88L)
                .leaderId(null)
                .itemId(502L)
                .itemTitle("终章")
                .nodeId(1002L)
                .nodeName("校对")
                .sort(1)
                .parallelSort(1)
                .instanceId(2002L)
                .status(TaskInstanceStatus.COMPLETED)
                .completedAt(now.minusDays(2))
                .createdAt(now.minusDays(5))
                .updatedAt(now.minusDays(2))
                .build();
        when(taskInstanceMapper.selectWorkshopBlockerNodeRows(1L, 1L, null)).thenReturn(List.of(row));
        when(resourceService.getResourceReadUrls(List.of(99L))).thenReturn(Map.of(
                99L, new ResourceReadUrlGetResultBO("https://cdn/thumb99.png", 1L, "thumb/99.png")
        ));

        WorkshopBlockerPageResultBO result = service.getWorkshopBlockers(WorkshopBlockerListParamsBO.builder()
                .userId(1L)
                .orgId(1L)
                .scope(null)
                .blockerType(WorkshopBlockerType.ALL)
                .minStaleDays(0)
                .onlyRejected(false)
                .sortBy(WorkshopBlockerSortBy.STALE_DESC)
                .page(new PageParamsBO(1, 8))
                .build());

        assertThat(result.total()).isEqualTo(1L);
        assertThat(result.list().get(0).thumbnailUrl()).isEqualTo("https://cdn/thumb99.png?eo-img.resize=w/144/h/144");
        assertThat(result.list().get(0).items().get(0).allCompleted()).isTrue();
    }
}
