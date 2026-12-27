package online.longlian.app.service.project;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.mapper.ProjectMaintainerMapper;
import online.longlian.app.pojo.bo.common.OrganizationMemberDetailsResultBO;
import online.longlian.app.pojo.bo.common.ResourceReadUrlGetResultBO;
import online.longlian.app.pojo.bo.notification.NotificationBatchCreateParamsBO;
import online.longlian.app.pojo.bo.project.ProjectMaintainerListResultBO;
import online.longlian.app.pojo.bo.project.ProjectMaintainerMutationParamsBO;
import online.longlian.app.pojo.bo.project.workshop.ProjectWorkshopAddParamsBO;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.ProjectMaintainer;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.usecase.notification.InboxNotificationService;
import online.longlian.common.enumeration.InboxNotificationKind;
import online.longlian.common.enumeration.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProjectMaintainerServiceTest {

    @Mock
    private ProjectMaintainerMapper projectMaintainerMapper;
    @Mock
    private PlanningAccessPolicy planningAccessPolicy;
    @Mock
    private OrganizationMembershipService organizationMembershipService;
    @Mock
    private ProjectProgressHandler projectProgressHandler;
    @Mock
    private ResourceService resourceService;
    @Mock
    private InboxNotificationService inboxNotificationService;

    private ProjectMaintainerService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-27T12:00:00Z"), ZoneOffset.UTC);
        service = new ProjectMaintainerService(
                projectMaintainerMapper, planningAccessPolicy, organizationMembershipService,
                projectProgressHandler, resourceService, inboxNotificationService, clock);
    }

    @Test
    void listMaintainers_filtersInactiveMembersAndFormatsAvatar() {
        Project project = Project.builder().id(100L).orgId(1L).leaderId(10L).resourceStatus(Status.ENABLED).build();
        when(planningAccessPolicy.requireVisibleProject(100L, 1L)).thenReturn(project);
        when(projectMaintainerMapper.listByProjectId(100L)).thenReturn(List.of(
                ProjectMaintainer.builder().projectId(100L).userId(20L).createdAt(LocalDateTime.of(2026, 12, 27, 10, 0)).build(),
                ProjectMaintainer.builder().projectId(100L).userId(30L).createdAt(LocalDateTime.of(2026, 12, 27, 11, 0)).build()));
        when(organizationMembershipService.listMemberProfiles(1L, List.of(20L, 30L))).thenReturn(List.of(
                new OrganizationMemberDetailsResultBO(20L, "白露", 501L)));
        when(resourceService.getResourceReadUrls(List.of(501L))).thenReturn(
                Map.of(501L, new ResourceReadUrlGetResultBO("https://cdn.example/a.png", 1L, "k")));

        ProjectMaintainerListResultBO result = service.listMaintainers(100L, 1L);
        assertThat(result.maxCount()).isEqualTo(ProjectMaintainerService.MAX_MAINTAINERS);
        assertThat(result.list()).singleElement().satisfies(item -> {
            assertThat(item.userId()).isEqualTo(20L);
            assertThat(item.nickname()).isEqualTo("白露");
            assertThat(item.avatarUrl()).contains("eo-img.resize=w/64/h/64");
        });
    }

    @Test
    void addMaintainer_joinsWorkshopAndSendsGrantedNotification() {
        Project project = Project.builder().id(100L).orgId(1L).leaderId(10L).resourceStatus(Status.ENABLED).build();
        when(planningAccessPolicy.lockAdministeredProject(eq(100L), eq(10L), eq(1L), eq(true), any())).thenReturn(project);
        when(projectMaintainerMapper.listByProjectId(100L)).thenReturn(List.of());
        when(organizationMembershipService.listMemberProfiles(1L, List.of())).thenReturn(List.of());

        service.addMaintainer(ProjectMaintainerMutationParamsBO.builder()
                .projectId(100L).orgId(1L).operatorId(10L).targetUserId(20L).allowAdminOverride(true).build());

        verify(organizationMembershipService).requireAssignableMember(20L, 1L);
        verify(projectMaintainerMapper).insert(any(ProjectMaintainer.class));
        verify(projectProgressHandler).addToWorkshop(ProjectWorkshopAddParamsBO.builder()
                .projectId(100L).userId(20L).orgId(1L).build());

        ArgumentCaptor<NotificationBatchCreateParamsBO> captor = ArgumentCaptor.forClass(NotificationBatchCreateParamsBO.class);
        verify(inboxNotificationService).createBatch(captor.capture());
        assertThat(captor.getValue().getNotifications()).singleElement().satisfies(n -> {
            assertThat(n.getRecipientUserId()).isEqualTo(20L);
            assertThat(n.getKind()).isEqualTo(InboxNotificationKind.PROJECT_MAINTAINER_GRANTED);
            assertThat(n.getSourceId()).isEqualTo(100L);
        });
    }

    @Test
    void addMaintainer_rejectsWhenAtMaxLimit() {
        Project project = Project.builder().id(100L).orgId(1L).leaderId(10L).resourceStatus(Status.ENABLED).build();
        when(planningAccessPolicy.lockAdministeredProject(eq(100L), eq(10L), eq(1L), eq(true), any())).thenReturn(project);
        List<ProjectMaintainer> existing = LongStream.rangeClosed(21, 30)
                .mapToObj(uid -> ProjectMaintainer.builder().projectId(100L).userId(uid).build())
                .toList();
        when(projectMaintainerMapper.listByProjectId(100L)).thenReturn(existing);
        when(organizationMembershipService.listMemberProfiles(eq(1L), any())).thenReturn(
                LongStream.rangeClosed(21, 30)
                        .mapToObj(uid -> new OrganizationMemberDetailsResultBO(uid, "u" + uid, null))
                        .toList());

        assertThatThrownBy(() -> service.addMaintainer(ProjectMaintainerMutationParamsBO.builder()
                .projectId(100L).orgId(1L).operatorId(10L).targetUserId(99L).allowAdminOverride(true).build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("最多设置 10 名维护者");
        verify(projectMaintainerMapper, never()).insert(any(ProjectMaintainer.class));
    }

    @Test
    void removeMaintainer_sendsRevokedNotificationWhenDeleted() {
        Project project = Project.builder().id(100L).orgId(1L).leaderId(10L).resourceStatus(Status.ENABLED).build();
        when(planningAccessPolicy.lockAdministeredProject(eq(100L), eq(10L), eq(1L), eq(true), any())).thenReturn(project);
        when(projectMaintainerMapper.deleteByProjectIdAndUserId(100L, 20L)).thenReturn(1);

        service.removeMaintainer(ProjectMaintainerMutationParamsBO.builder()
                .projectId(100L).orgId(1L).operatorId(10L).targetUserId(20L).allowAdminOverride(true).build());

        ArgumentCaptor<NotificationBatchCreateParamsBO> captor = ArgumentCaptor.forClass(NotificationBatchCreateParamsBO.class);
        verify(inboxNotificationService).createBatch(captor.capture());
        assertThat(captor.getValue().getNotifications()).singleElement().satisfies(n -> {
            assertThat(n.getRecipientUserId()).isEqualTo(20L);
            assertThat(n.getKind()).isEqualTo(InboxNotificationKind.PROJECT_MAINTAINER_REVOKED);
            assertThat(n.getSourceId()).isEqualTo(100L);
        });
    }

    @Test
    void addMaintainer_rejectsLeaderDuplicateAndCleansStaleRecords() {
        Project project = Project.builder().id(100L).orgId(1L).leaderId(10L).resourceStatus(Status.ENABLED).build();
        when(planningAccessPolicy.lockAdministeredProject(eq(100L), eq(10L), eq(1L), eq(false), any())).thenReturn(project);

        assertThatThrownBy(() -> service.addMaintainer(ProjectMaintainerMutationParamsBO.builder()
                .projectId(100L).orgId(1L).operatorId(10L).targetUserId(10L).allowAdminOverride(false).build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("企划负责人无需重复设为维护者");

        when(projectMaintainerMapper.listByProjectId(100L)).thenReturn(List.of(
                ProjectMaintainer.builder().projectId(100L).userId(20L).build(),
                ProjectMaintainer.builder().projectId(100L).userId(99L).build()));
        assertThatThrownBy(() -> service.addMaintainer(ProjectMaintainerMutationParamsBO.builder()
                .projectId(100L).orgId(1L).operatorId(10L).targetUserId(20L).allowAdminOverride(false).build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("该成员已是企划维护者");

        when(organizationMembershipService.listMemberProfiles(1L, List.of(20L, 99L))).thenReturn(List.of(
                new OrganizationMemberDetailsResultBO(20L, "白露", null)));
        service.addMaintainer(ProjectMaintainerMutationParamsBO.builder()
                .projectId(100L).orgId(1L).operatorId(10L).targetUserId(21L).allowAdminOverride(false).build());
        verify(projectMaintainerMapper).deleteByProjectIdAndUserIds(100L, List.of(99L));
    }

    @Test
    void listMaintainersAndActiveIds_handleEmptyRows() {
        Project project = Project.builder().id(100L).orgId(1L).leaderId(10L).resourceStatus(Status.ENABLED).build();
        when(planningAccessPolicy.requireVisibleProject(100L, 1L)).thenReturn(project);
        when(projectMaintainerMapper.listByProjectId(100L)).thenReturn(List.of());

        assertThat(service.listMaintainers(100L, 1L).list()).isEmpty();
        assertThat(service.listActiveMaintainerIds(100L, 1L)).isEmpty();
    }
}
