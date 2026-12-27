package online.longlian.app.service.project;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.ProjectWorkshopMapper;
import online.longlian.app.pojo.bo.project.ProjectMemberListParamsBO;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.ResourceReadUrlGetResultBO;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.ProjectWorkshop;
import online.longlian.app.pojo.bo.common.OrganizationMemberDetailsResultBO;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.service.workflow.task.ProjectMemberSubmissionStats;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.common.enumeration.Status;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProjectMembersTest {
    @Mock private ProjectMapper projectMapper;
    @Mock private ProjectWorkshopMapper projectWorkshopMapper;
    @Mock private online.longlian.app.mapper.ProjectMaintainerMapper projectMaintainerMapper;
    @Mock private OrganizationMembershipService organizationMembershipService;
    @Mock private ResourceService resourceService;
    @Mock private ProjectMemberSubmissionStats projectMemberSubmissionStats;
    private ProjectService service;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), ProjectWorkshop.class);
        service = new ProjectService(
                projectMapper, null, projectWorkshopMapper, projectMaintainerMapper, null, resourceService,
                null, null, null, null, null, organizationMembershipService,
                new PlanningAccessPolicy(projectMapper, projectMaintainerMapper, mock(online.longlian.app.service.rbac.OrgRbacService.class)),
                null, projectMemberSubmissionStats,
                org.mockito.Mockito.mock(online.longlian.app.infra.event.DomainEventBus.class),
                org.mockito.Mockito.mock(online.longlian.app.service.user.UserSummaryResolver.class),
                null,
                null,
                null);
        lenient().when(projectMaintainerMapper.listByProjectId(any())).thenReturn(List.of());
        lenient().when(projectMemberSubmissionStats.forMembers(any(), any())).thenReturn(Map.of());
    }

    /** 关联先去重，档案过滤后分页，资源只批量加载当前页。 */
    @Test
    void shouldDeduplicateMembersAndLoadOnlyPageAvatars() {
        visibleProject();
        when(projectWorkshopMapper.selectList(any())).thenReturn(List.of(
                association(1L), association(1L), association(2L), association(3L)));
        when(organizationMembershipService.listMemberProfiles(1L, List.of(1L, 2L, 3L))).thenReturn(List.of(
                new OrganizationMemberDetailsResultBO(1L, "creator", 11L),
                new OrganizationMemberDetailsResultBO(2L, "member", 12L)));
        when(resourceService.getResourceReadUrls(List.of(12L))).thenReturn(
                Map.of(12L, new ResourceReadUrlGetResultBO("avatar", 1L, "key")));

        var result = service.getProjectMembers(params(2, 1));
        assertThat(result.getTotal()).isEqualTo(2);
        assertThat(result.getList()).singleElement().satisfies(member -> {
            assertThat(member.getUserId()).isEqualTo(2L);
            assertThat(member.getNickname()).isEqualTo("member");
            assertThat(member.getAvatarUrl()).isEqualTo("avatar?eo-img.resize=w/64/h/64");
            assertThat(member.getIsCreator()).isFalse();
            assertThat(member.getLastSubmittedAt()).isNull();
            assertThat(member.getCompletedCount()).isZero();
        });
        verify(resourceService).getResourceReadUrls(List.of(12L));
        verify(resourceService, never()).getResourceReadUrl(any());
    }

    /** 负责人只按真实关联标记，未设置头像不应查询单资源。 */
    @Test
    void shouldMarkAssociatedCreatorWithoutAvatar() {
        visibleProject();
        when(projectWorkshopMapper.selectList(any())).thenReturn(List.of(association(1L)));
        when(organizationMembershipService.listMemberProfiles(1L, List.of(1L)))
                .thenReturn(List.of(new OrganizationMemberDetailsResultBO(1L, "creator", null)));
        when(resourceService.getResourceReadUrls(List.of())).thenReturn(Map.of());
        var result = service.getProjectMembers(params(1, 12));
        assertThat(result.getList()).singleElement().satisfies(member -> {
            assertThat(member.getIsCreator()).isTrue();
            assertThat(member.getAvatarUrl()).isNull();
        });
    }

    /** 空关联不能凭负责人字段制造成员；超出最后一页保留总数。 */
    @Test
    void shouldReturnEmptyWithoutInventingCreator() {
        visibleProject();
        when(projectWorkshopMapper.selectList(any())).thenReturn(List.of());
        when(organizationMembershipService.listMemberProfiles(1L, List.of())).thenReturn(List.of());
        var result = service.getProjectMembers(params(Integer.MAX_VALUE, 100));
        assertThat(result.getList()).isEmpty();
        assertThat(result.getTotal()).isZero();
    }

    /** 不存在、跨组织和禁用企划统一不可见，不能继续查询成员。 */
    @Test
    void shouldRejectInvisibleProjectsBeforeReadingMembers() {
        for (Project project : new Project[]{null,
                Project.builder().id(1L).orgId(2L).resourceStatus(Status.ENABLED).build(),
                Project.builder().id(1L).orgId(1L).resourceStatus(Status.DISABLED).build()}) {
            when(projectMapper.selectById(1L)).thenReturn(project);
            assertThatThrownBy(() -> service.getProjectMembers(params(1, 12))).isInstanceOf(AppException.class);
        }
        verifyNoInteractions(projectWorkshopMapper, organizationMembershipService, resourceService, projectMemberSubmissionStats);
    }

    private void visibleProject() {
        when(projectMapper.selectById(1L)).thenReturn(Project.builder()
                .id(1L).orgId(1L).creatorId(1L).leaderId(1L).resourceStatus(Status.ENABLED).build());
    }

    private ProjectWorkshop association(long userId) {
        return ProjectWorkshop.builder().projectId(1L).userId(userId).build();
    }

    private ProjectMemberListParamsBO params(int pageNum, int pageSize) {
        return ProjectMemberListParamsBO.builder().projectId(1L).orgId(1L)
                .page(new PageParamsBO(pageNum, pageSize)).build();
    }

    @Test
    void shouldSortMembersByLeaderThenMaintainerThenRegularMember() {
        when(projectMapper.selectById(1L)).thenReturn(Project.builder()
                .id(1L).orgId(1L).creatorId(1L).leaderId(30L).resourceStatus(Status.ENABLED).build());
        when(projectWorkshopMapper.selectList(any())).thenReturn(List.of(
                association(5L), association(10L), association(20L), association(30L), association(15L)));
        when(projectMaintainerMapper.listByProjectId(1L)).thenReturn(List.of(
                online.longlian.app.pojo.entity.ProjectMaintainer.builder().projectId(1L).userId(20L).build(),
                online.longlian.app.pojo.entity.ProjectMaintainer.builder().projectId(1L).userId(10L).build()));
        when(organizationMembershipService.listMemberProfiles(eq(1L), any())).thenReturn(List.of(
                new OrganizationMemberDetailsResultBO(5L, "member-5", null),
                new OrganizationMemberDetailsResultBO(10L, "maintainer-10", null),
                new OrganizationMemberDetailsResultBO(15L, "member-15", null),
                new OrganizationMemberDetailsResultBO(20L, "maintainer-20", null),
                new OrganizationMemberDetailsResultBO(30L, "leader-30", null)));

        var result = service.getProjectMembers(params(1, 10));
        assertThat(result.getList()).extracting(online.longlian.app.pojo.bo.project.ProjectMemberResultBO::getUserId)
                .containsExactly(30L, 10L, 20L, 5L, 15L);
        assertThat(result.getList()).extracting(online.longlian.app.pojo.bo.project.ProjectMemberResultBO::getIsLeader)
                .containsExactly(true, false, false, false, false);
        assertThat(result.getList()).extracting(online.longlian.app.pojo.bo.project.ProjectMemberResultBO::getIsMaintainer)
                .containsExactly(false, true, true, false, false);
    }
}
