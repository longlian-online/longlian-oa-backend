package online.longlian.app.service.project;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.ProjectTypeMapper;
import online.longlian.app.mapper.ProjectWorkshopMapper;
import online.longlian.app.pojo.bo.project.ProjectCreateParamsBO;
import online.longlian.app.pojo.bo.project.ProjectAccessParamsBO;
import online.longlian.app.pojo.bo.project.ProjectDeleteParamsBO;
import online.longlian.app.pojo.bo.project.ProjectDetailResultBO;
import online.longlian.app.pojo.bo.project.ProjectProgressBO;
import online.longlian.app.pojo.bo.project.ProjectUpdateParamsBO;
import online.longlian.app.pojo.bo.project.ProjectListParamsBO;
import online.longlian.app.pojo.bo.project.ProjectListResultBO;
import online.longlian.app.pojo.bo.project.ProjectTransferLeaderParamsBO;
import online.longlian.app.pojo.bo.project.ProjectSearchParamsBO;
import online.longlian.app.pojo.bo.project.ProjectSearchResultBO;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.pojo.bo.common.ResourceBindParamsBO;
import online.longlian.app.pojo.bo.project.workshop.ProjectWorkshopAddParamsBO;
import online.longlian.app.pojo.bo.project.workshop.ProjectWorkshopRemoveParamsBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.ProjectType;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.service.project.type.ProjectTypeCustomFormService;
import online.longlian.app.service.workflow.task.ProjectMemberSubmissionStats;
import online.longlian.app.usecase.mytask.ClaimedTaskLoadService;
import online.longlian.app.usecase.notification.InboxNotificationService;
import online.longlian.app.pojo.bo.notification.NotificationBatchCreateParamsBO;
import online.longlian.common.enumeration.InboxNotificationKind;
import online.longlian.app.pojo.entity.ProjectWorkshop;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.common.enumeration.Status;
import org.apache.ibatis.builder.MapperBuilderAssistant;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProjectServiceTest {

    @Mock
    private ProjectMapper projectMapper;
    @Mock
    private ProjectTypeMapper projectTypeMapper;
    @Mock
    private ProjectWorkshopMapper projectWorkshopMapper;
    @Mock
    private ItemMapper itemMapper;
    @Mock
    private ResourceService resourceService;
    @Mock
    private ProjectQueryBuilder projectQueryBuilder;
    @Mock
    private ProjectAssembler projectAssembler;
    @Mock
    private ProjectProgressHandler projectProgressHandler;
    @Mock
    private ProjectTypeCustomFormService projectTypeCustomFormService;
    @Mock
    private ProjectAttachmentHandler projectAttachmentHandler;
    @Mock
    private OrganizationMembershipService organizationMembershipService;
    @Mock
    private online.longlian.app.service.rbac.OrgRbacService orgRbacService;
    @Mock
    private ClaimedTaskLoadService claimedTaskLoadService;
    @Mock
    private ProjectMemberSubmissionStats projectMemberSubmissionStats;
    @Mock
    private InboxNotificationService inboxNotificationService;
    @Mock
    private org.springframework.context.ApplicationEventPublisher eventPublisher;

    private ProjectService service;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), Project.class);
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), Item.class);
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), ProjectWorkshop.class);
        online.longlian.app.mapper.ProjectMaintainerMapper projectMaintainerMapper = org.mockito.Mockito.mock(online.longlian.app.mapper.ProjectMaintainerMapper.class);
        lenient().when(projectMaintainerMapper.listByProjectId(any())).thenReturn(List.of());
        service = new ProjectService(
                projectMapper,
                projectTypeMapper,
                projectWorkshopMapper,
                projectMaintainerMapper,
                itemMapper,
                resourceService,
                projectQueryBuilder,
                projectAssembler,
                projectProgressHandler,
                projectTypeCustomFormService,
                projectAttachmentHandler,
                organizationMembershipService,
                new PlanningAccessPolicy(projectMapper, projectMaintainerMapper, orgRbacService),
                claimedTaskLoadService,
                projectMemberSubmissionStats,
                org.mockito.Mockito.mock(online.longlian.app.infra.event.DomainEventBus.class),
                org.mockito.Mockito.mock(online.longlian.app.service.user.UserSummaryResolver.class),
                inboxNotificationService,
                eventPublisher,
                Clock.fixed(Instant.parse("2026-09-19T00:00:00Z"), ZoneOffset.UTC)
        );
        lenient().when(orgRbacService.hasPermission(any(), any(), any())).thenReturn(false);
        lenient().when(itemMapper.selectCount(any())).thenReturn(0L);
        lenient().when(projectTypeCustomFormService.requiredFieldNames(any(), any())).thenReturn(List.of());
    }

    @Test
    void getProjectTypes_returnsEmptyWithoutLoadingCustomForms() {
        when(projectTypeMapper.selectList(any())).thenReturn(List.of());

        assertThat(service.getProjectTypes(1L)).isEmpty();
        verify(projectTypeCustomFormService, never()).listByTypeIds(any(), any());
    }

    /** 非法 metadata 不应创建项目或绑定资源。 */
    @Test
    void shouldRejectInvalidMetadataOnCreate() {
        when(projectTypeMapper.selectById(10L)).thenReturn(
                ProjectType.builder().id(10L).orgId(1L).status(Status.ENABLED).build());
        assertThatThrownBy(() -> service.createProject(ProjectCreateParamsBO.builder()
                .orgId(1L).typeId(10L).metadata("{\"tags\":[{\"key\":\"作者\",\"value\":1}]}").build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode()));
        verify(projectMapper, never()).insert(any(Project.class));
        verify(resourceService, never()).bindBizResource(any());
    }

    @Test
    void shouldRejectCreateWhenRequiredCustomFieldIsBlank() {
        when(projectTypeMapper.selectById(10L)).thenReturn(
                ProjectType.builder().id(10L).orgId(1L).status(Status.ENABLED).build());
        when(projectTypeCustomFormService.requiredFieldNames(1L, 10L)).thenReturn(List.of("作者", "状态"));

        assertThatThrownBy(() -> service.createProject(ProjectCreateParamsBO.builder()
                .orgId(1L).typeId(10L)
                .metadata("{\"tags\":[],\"fields\":[{\"name\":\"作者\",\"value\":\"  \"},{\"name\":\"备注\",\"value\":\"有\"}]}")
                .build()))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode());
                    assertThat(ex.getMessage()).isEqualTo("请填写必填字段：作者、状态");
                });
        verify(projectMapper, never()).insert(any(Project.class));
    }

    /** 非法 metadata 不应修改现有项目或封面绑定。 */
    @Test
    void shouldRejectInvalidMetadataOnUpdate() {
        when(projectMapper.selectById(100L)).thenReturn(Project.builder()
                .id(100L).orgId(1L).creatorId(2L).leaderId(2L).resourceStatus(Status.ENABLED).build());
        assertThatThrownBy(() -> service.updateProject(ProjectUpdateParamsBO.builder()
                .projectId(100L).orgId(1L).userId(2L)
                .metadata("{\"tags\":[{\"key\":\"作者\",\"value\":\"山田\",\"extra\":true}]}").build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode()));
        verify(projectMapper, never()).update(any(), any(LambdaUpdateWrapper.class));
        verify(resourceService, never()).bindBizResource(any());
    }

    @Test
    void createProject_addsCreatorToWorkshop() {
        when(projectTypeMapper.selectById(10L)).thenReturn(
                ProjectType.builder().id(10L).orgId(1L).status(Status.ENABLED).build());
        doAnswer(invocation -> {
            invocation.getArgument(0, Project.class).setId(100L);
            return 1;
        }).when(projectMapper).insert(any(Project.class));

        service.createProject(ProjectCreateParamsBO.builder()
                .orgId(1L)
                .creatorId(2L)
                .title("测试企划")
                .alias("alias")
                .typeId(10L)
                .metadata("{\"tags\":[]}")
                .description("描述")
                .coverFileId(20L)
                .build());

        ArgumentCaptor<ProjectWorkshopAddParamsBO> workshopCaptor =
                ArgumentCaptor.forClass(ProjectWorkshopAddParamsBO.class);
        ArgumentCaptor<Project> projectCaptor = ArgumentCaptor.forClass(Project.class);
        verify(projectMapper).insert(projectCaptor.capture());
        assertThat(projectCaptor.getValue().getResourceStatus()).isEqualTo(Status.ENABLED);
        verify(projectProgressHandler).addToWorkshop(workshopCaptor.capture());
        assertThat(workshopCaptor.getValue().getProjectId()).isEqualTo(100L);
        assertThat(workshopCaptor.getValue().getUserId()).isEqualTo(2L);
        assertThat(workshopCaptor.getValue().getOrgId()).isEqualTo(1L);
    }

    @Test
    void createProject_invalidType_doesNotAddToWorkshop() {
        when(projectTypeMapper.selectById(10L)).thenReturn(null);

        assertThatThrownBy(() -> service.createProject(ProjectCreateParamsBO.builder()
                .orgId(1L)
                .creatorId(2L)
                .title("测试企划")
                .alias("alias")
                .typeId(10L)
                .metadata("{\"tags\":[]}")
                .description("描述")
                .coverFileId(20L)
                .build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode()));

        verify(projectMapper, never()).insert(any(Project.class));
        verify(projectProgressHandler, never()).addToWorkshop(any());
    }

    @Test
    void updateProject_nonCreator_throwsUnauthorized() {
        when(projectMapper.selectById(100L)).thenReturn(Project.builder()
                .id(100L)
                .orgId(1L)
                .creatorId(3L).leaderId(3L)
                .resourceStatus(Status.ENABLED)
                .build());

        assertThatThrownBy(() -> service.updateProject(ProjectUpdateParamsBO.builder()
                .projectId(100L)
                .orgId(1L)
                .userId(2L)
                .title("新标题")
                .build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
    }

    @Test
    void updateProject_withoutCoverFileId_preservesCoverAndBinding() {
        when(projectMapper.selectById(100L)).thenReturn(Project.builder()
                .id(100L).orgId(1L).creatorId(2L).leaderId(2L)
                .coverFileId(20L).resourceStatus(Status.ENABLED).build());

        service.updateProject(ProjectUpdateParamsBO.builder()
                .projectId(100L).orgId(1L).userId(2L)
                .title("新标题").alias("new_alias")
                .metadata("{\"tags\":[]}").description("新描述").build());

        @SuppressWarnings("rawtypes")
        ArgumentCaptor<LambdaUpdateWrapper> updateCaptor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(projectMapper).update(any(), updateCaptor.capture());
        assertThat(updateCaptor.getValue().getSqlSet())
                .contains("title", "alias", "metadata", "description", "updated_at")
                .doesNotContain("cover_file_id")
                .doesNotContain("thumbnail_file_id")
                .doesNotContain("type_id");
        verify(resourceService, never()).bindBizResource(any());
    }

    @Test
    void updateProject_withTypeId_updatesType() {
        when(projectMapper.selectById(100L)).thenReturn(Project.builder()
                .id(100L).orgId(1L).creatorId(2L).leaderId(2L).typeId(10L).resourceStatus(Status.ENABLED).build());
        when(projectTypeMapper.selectById(11L)).thenReturn(ProjectType.builder()
                .id(11L).orgId(1L).status(Status.ENABLED).build());

        service.updateProject(ProjectUpdateParamsBO.builder()
                .projectId(100L).orgId(1L).userId(2L)
                .title("新标题").alias("new_alias")
                .metadata("{\"tags\":[]}").description("新描述")
                .typeId(11L).build());

        @SuppressWarnings("rawtypes")
        ArgumentCaptor<LambdaUpdateWrapper> updateCaptor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(projectMapper).update(any(), updateCaptor.capture());
        assertThat(updateCaptor.getValue().getSqlSet()).contains("type_id");
        assertThat(updateCaptor.getValue().getParamNameValuePairs().values()).contains(11L);
    }

    @Test
    void updateProject_disabledType_throwsParameterError() {
        when(projectMapper.selectById(100L)).thenReturn(Project.builder()
                .id(100L).orgId(1L).creatorId(2L).leaderId(2L).typeId(10L).resourceStatus(Status.ENABLED).build());
        when(projectTypeMapper.selectById(11L)).thenReturn(ProjectType.builder()
                .id(11L).orgId(1L).status(Status.DISABLED).build());

        assertThatThrownBy(() -> service.updateProject(ProjectUpdateParamsBO.builder()
                .projectId(100L).orgId(1L).userId(2L)
                .title("新标题").alias("new_alias")
                .metadata("{\"tags\":[]}").description("新描述")
                .typeId(11L).build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode()));
        verify(projectMapper, never()).update(any(), any());
    }

    @Test
    void updateProject_otherOrganizationType_throwsParameterError() {
        when(projectMapper.selectById(100L)).thenReturn(Project.builder()
                .id(100L).orgId(1L).creatorId(2L).leaderId(2L).typeId(10L).resourceStatus(Status.ENABLED).build());
        when(projectTypeMapper.selectById(11L)).thenReturn(ProjectType.builder()
                .id(11L).orgId(2L).status(Status.ENABLED).build());

        assertThatThrownBy(() -> service.updateProject(ProjectUpdateParamsBO.builder()
                .projectId(100L).orgId(1L).userId(2L)
                .title("新标题").alias("new_alias")
                .metadata("{\"tags\":[]}").description("新描述")
                .typeId(11L).build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode()));
        verify(projectMapper, never()).update(any(), any());
    }

    @Test
    void updateProject_missingType_throwsParameterError() {
        when(projectMapper.selectById(100L)).thenReturn(Project.builder()
                .id(100L).orgId(1L).creatorId(2L).leaderId(2L).typeId(10L).resourceStatus(Status.ENABLED).build());
        when(projectTypeMapper.selectById(11L)).thenReturn(null);

        assertThatThrownBy(() -> service.updateProject(ProjectUpdateParamsBO.builder()
                .projectId(100L).orgId(1L).userId(2L)
                .title("新标题").alias("new_alias")
                .metadata("{\"tags\":[]}").description("新描述")
                .typeId(11L).build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode()));
        verify(projectMapper, never()).update(any(), any());
    }

    @Test
    void updateProject_withCoverFileId_replacesCoverAndBinding() {
        when(projectMapper.selectById(100L)).thenReturn(Project.builder()
                .id(100L).orgId(1L).creatorId(2L).leaderId(2L)
                .coverFileId(20L).resourceStatus(Status.ENABLED).build());

        service.updateProject(ProjectUpdateParamsBO.builder()
                .projectId(100L).orgId(1L).userId(2L)
                .title("新标题").alias("new_alias")
                .metadata("{\"tags\":[]}").description("新描述")
                .coverFileId(21L).build());

        @SuppressWarnings("rawtypes")
        ArgumentCaptor<LambdaUpdateWrapper> updateCaptor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(projectMapper).update(any(), updateCaptor.capture());
        assertThat(updateCaptor.getValue().getSqlSet()).contains("cover_file_id");
        assertThat(updateCaptor.getValue().getParamNameValuePairs().values()).contains(21L);
        ArgumentCaptor<ResourceBindParamsBO> bindCaptor = ArgumentCaptor.forClass(ResourceBindParamsBO.class);
        verify(resourceService).bindBizResource(bindCaptor.capture());
        assertThat(bindCaptor.getValue().getResourceId()).isEqualTo(21L);
    }

    @Test
    void updateProject_sameCoverAndThumbnailDoNotBindAgain() {
        when(projectMapper.selectById(100L)).thenReturn(Project.builder()
                .id(100L).orgId(1L).creatorId(2L).leaderId(2L)
                .coverFileId(20L).thumbnailFileId(30L).resourceStatus(Status.ENABLED).build());

        service.updateProject(ProjectUpdateParamsBO.builder()
                .projectId(100L).orgId(1L).userId(2L)
                .title("新标题").alias("new_alias")
                .metadata("{\"tags\":[]}").description("新描述")
                .coverFileId(20L).thumbnailFileId(30L).build());

        verify(resourceService, never()).bindBizResource(any());
    }

    @Test
    void createProject_withThumbnail_bindsThumbnailSeparatelyFromCover() {
        when(projectTypeMapper.selectById(10L)).thenReturn(
                ProjectType.builder().id(10L).orgId(1L).status(Status.ENABLED).build());
        doAnswer(invocation -> {
            invocation.getArgument(0, Project.class).setId(100L);
            return 1;
        }).when(projectMapper).insert(any(Project.class));

        service.createProject(ProjectCreateParamsBO.builder()
                .orgId(1L)
                .creatorId(2L)
                .title("测试企划")
                .alias("alias")
                .typeId(10L)
                .metadata("{\"tags\":[]}")
                .description("描述")
                .coverFileId(20L)
                .thumbnailFileId(21L)
                .build());

        ArgumentCaptor<Project> projectCaptor = ArgumentCaptor.forClass(Project.class);
        verify(projectMapper).insert(projectCaptor.capture());
        assertThat(projectCaptor.getValue().getThumbnailFileId()).isEqualTo(21L);
        ArgumentCaptor<ResourceBindParamsBO> bindCaptor = ArgumentCaptor.forClass(ResourceBindParamsBO.class);
        verify(resourceService, times(2)).bindBizResource(bindCaptor.capture());
        assertThat(bindCaptor.getAllValues())
                .anySatisfy(bind -> {
                    assertThat(bind.getBizType()).isEqualTo("thumbnail");
                    assertThat(bind.getResourceId()).isEqualTo(21L);
                    assertThat(bind.getBizId()).isEqualTo(100L);
                });
    }

    @Test
    void updateProject_withThumbnail_replacesThumbnailWithoutCover() {
        when(projectMapper.selectById(100L)).thenReturn(Project.builder()
                .id(100L).orgId(1L).creatorId(2L).leaderId(2L)
                .coverFileId(20L).thumbnailFileId(30L).resourceStatus(Status.ENABLED).build());

        service.updateProject(ProjectUpdateParamsBO.builder()
                .projectId(100L).orgId(1L).userId(2L)
                .title("新标题").alias("new_alias")
                .metadata("{\"tags\":[]}").description("新描述")
                .thumbnailFileId(31L).build());

        @SuppressWarnings("rawtypes")
        ArgumentCaptor<LambdaUpdateWrapper> updateCaptor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(projectMapper).update(any(), updateCaptor.capture());
        assertThat(updateCaptor.getValue().getSqlSet())
                .contains("thumbnail_file_id")
                .doesNotContain("cover_file_id");
        ArgumentCaptor<ResourceBindParamsBO> bindCaptor = ArgumentCaptor.forClass(ResourceBindParamsBO.class);
        verify(resourceService).bindBizResource(bindCaptor.capture());
        assertThat(bindCaptor.getValue().getBizType()).isEqualTo("thumbnail");
        assertThat(bindCaptor.getValue().getResourceId()).isEqualTo(31L);
    }

    @Test
    void getProjectDetail_returnsThumbnailUrl() {
        when(projectMapper.selectById(100L)).thenReturn(Project.builder()
                .id(100L).orgId(1L).creatorId(2L).leaderId(2L).title("测试企划")
                .coverFileId(20L).thumbnailFileId(21L).resourceStatus(Status.ENABLED).build());
        when(resourceService.getResourceReadUrl(20L)).thenReturn("https://cdn/cover.png");
        when(resourceService.getResourceReadUrl(21L)).thenReturn("https://cdn/thumb.png");
        when(projectWorkshopMapper.selectCount(any())).thenReturn(0L);
        when(projectProgressHandler.computeProgress(100L)).thenReturn(ProjectProgressBO.builder()
                .progressPercent(0).claimedTaskCount(0).pendingTaskCount(0).build());

        ProjectDetailResultBO result = service.getProjectDetail(100L, 2L, 1L);

        assertThat(result.getCoverUrl()).isEqualTo("https://cdn/cover.png");
        assertThat(result.getThumbnailUrl()).isEqualTo("https://cdn/thumb.png");
    }

    @Test
    void addToWorkshop_projectFromAnotherOrganization_throwsNotFound() {
        when(projectMapper.selectById(100L)).thenReturn(Project.builder()
                .id(100L)
                .orgId(2L)
                .build());

        assertThatThrownBy(() -> service.addToWorkshop(ProjectWorkshopAddParamsBO.builder()
                .projectId(100L)
                .userId(2L)
                .orgId(1L)
                .build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.DATA_NOT_EXIT.getCode()));

        verify(projectProgressHandler, never()).addToWorkshop(any());
    }

    @Test
    void removeFromWorkshop_missingProject_throwsNotFound() {
        when(projectMapper.selectById(100L)).thenReturn(null);

        assertThatThrownBy(() -> service.removeFromWorkshop(ProjectWorkshopRemoveParamsBO.builder()
                .projectId(100L)
                .userId(2L)
                .orgId(1L)
                .build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.DATA_NOT_EXIT.getCode()));
    }

    @Test
    void removeFromWorkshop_creator_throwsUnauthorized() {
        when(projectMapper.selectById(100L)).thenReturn(Project.builder()
                .id(100L)
                .orgId(1L)
                .creatorId(2L).leaderId(2L)
                .resourceStatus(Status.ENABLED)
                .build());

        assertThatThrownBy(() -> service.removeFromWorkshop(ProjectWorkshopRemoveParamsBO.builder()
                .projectId(100L)
                .userId(2L)
                .orgId(1L)
                .build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        verify(projectWorkshopMapper, never()).update(any(), any());
    }

    /** 主动退出前必须处理未完成任务，由事务回滚成员关联的删除。 */
    @Test
    void shouldRejectLeavingWithClaimedTasks() {
        when(projectMapper.selectById(100L)).thenReturn(Project.builder()
                .id(100L).orgId(1L).creatorId(1L).leaderId(1L).resourceStatus(Status.ENABLED).build());
        when(claimedTaskLoadService.hasClaimedTasksInProject(any())).thenReturn(true);

        assertThatThrownBy(() -> service.removeFromWorkshop(ProjectWorkshopRemoveParamsBO.builder()
                .projectId(100L).userId(2L).orgId(1L).build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.OPERATION_FAIL.getCode()));
    }

    /** 已完成责任不会阻止退出，任务历史的保留由任务模块负责。 */
    @Test
    void shouldAllowLeavingWithoutClaimedTasks() {
        when(projectMapper.selectById(100L)).thenReturn(Project.builder()
                .id(100L).orgId(1L).creatorId(1L).leaderId(1L).resourceStatus(Status.ENABLED).build());

        service.removeFromWorkshop(ProjectWorkshopRemoveParamsBO.builder()
                .projectId(100L).userId(2L).orgId(1L).build());

        verify(projectWorkshopMapper).update(any(), any());
        verify(claimedTaskLoadService).hasClaimedTasksInProject(
                online.longlian.app.pojo.bo.workflow.mytask.ProjectClaimedTaskParamsBO.builder()
                        .projectId(100L).assigneeId(2L).build());
    }

    @Test
    void getProjectDetail_disabledProject_throwsNotFound() {
        when(projectMapper.selectById(100L)).thenReturn(Project.builder()
                .id(100L)
                .orgId(1L)
                .resourceStatus(Status.DISABLED)
                .build());

        assertThatThrownBy(() -> service.getProjectDetail(100L, 2L, 1L))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.DATA_NOT_EXIT.getCode()));
    }

    @Test
    void getProjectDetail_returnsCreatedAt() {
        LocalDateTime createdAt = LocalDateTime.of(2026, 3, 1, 8, 30);
        when(projectMapper.selectById(100L)).thenReturn(Project.builder()
                .id(100L)
                .orgId(1L)
                .creatorId(2L).leaderId(2L)
                .title("测试企划")
                .resourceStatus(Status.ENABLED)
                .createdAt(createdAt)
                .build());
        when(projectWorkshopMapper.selectCount(any())).thenReturn(0L);
        when(projectProgressHandler.computeProgress(100L)).thenReturn(ProjectProgressBO.builder()
                .progressPercent(0)
                .claimedTaskCount(0)
                .pendingTaskCount(0)
                .build());

        ProjectDetailResultBO result = service.getProjectDetail(100L, 2L, 1L);

        assertThat(result.getCreatedAt()).isEqualTo(createdAt);
    }

    @Test
    void updateProject_disabledProject_throwsNotFound() {
        when(projectMapper.selectById(100L)).thenReturn(disabledProject());

        assertThatThrownBy(() -> service.updateProject(ProjectUpdateParamsBO.builder()
                .projectId(100L)
                .orgId(1L)
                .userId(2L)
                .title("新标题")
                .build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.DATA_NOT_EXIT.getCode()));

        verify(projectMapper, never()).update(any(), any());
    }

    @Test
    void addToWorkshop_disabledProject_throwsNotFound() {
        when(projectMapper.selectById(100L)).thenReturn(disabledProject());

        assertThatThrownBy(() -> service.addToWorkshop(ProjectWorkshopAddParamsBO.builder()
                .projectId(100L)
                .userId(2L)
                .orgId(1L)
                .build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.DATA_NOT_EXIT.getCode()));

        verify(projectProgressHandler, never()).addToWorkshop(any());
    }

    @Test
    void removeFromWorkshop_disabledProject_throwsNotFound() {
        when(projectMapper.selectById(100L)).thenReturn(disabledProject());

        assertThatThrownBy(() -> service.removeFromWorkshop(ProjectWorkshopRemoveParamsBO.builder()
                .projectId(100L)
                .userId(2L)
                .orgId(1L)
                .build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.DATA_NOT_EXIT.getCode()));

        verify(projectWorkshopMapper, never()).update(any(), any());
    }

    private Project disabledProject() {
        return Project.builder()
                .id(100L)
                .orgId(1L)
                .creatorId(2L).leaderId(2L)
                .resourceStatus(Status.DISABLED)
                .build();
    }

    @Test
    void getProjectList_searchUsesDatabasePaginationAndOnlyReordersReturnedMetadata() throws Exception {
        String original = "{\"tags\":[{\"key\":\"author\",\"value\":\"山田\"},{\"key\":\"series\",\"value\":\"星海\"}]}";
        Project project = Project.builder().id(1L).metadata(original).build();
        ProjectSearchResultBO row = new ProjectSearchResultBO();
        row.setProject(project);
        row.setMatchedMetadataPaths("[\"$.tags[1].value\"]");
        Page<ProjectSearchResultBO> page = new Page<>(2, 10, 12);
        page.setRecords(List.of(row));
        when(projectMapper.selectSearchPage(any(), any())).thenReturn(page);
        when(projectAssembler.assembleList(List.of(project), 7L)).thenReturn(List.of(
                ProjectListResultBO.builder().id(1L).metadata(original).build()));

        PageResultBO<ProjectListResultBO> result = service.getProjectList(ProjectListParamsBO.builder()
                .orgId(7L).keyword(" 星海 ").page(new PageParamsBO(2, 10)).build());

        ArgumentCaptor<ProjectSearchParamsBO> searchCaptor = ArgumentCaptor.forClass(ProjectSearchParamsBO.class);
        verify(projectMapper).selectSearchPage(any(), searchCaptor.capture());
        assertThat(searchCaptor.getValue().getOrgId()).isEqualTo(7L);
        assertThat(searchCaptor.getValue().getKeyword()).isEqualTo("星海");
        assertThat(result.getTotal()).isEqualTo(12);
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(result.getList().getFirst().getMetadata())
                .get("tags").get(0).get("key").asText()).isEqualTo("series");
        assertThat(project.getMetadata()).isEqualTo(original);
        verify(projectMapper, never()).selectPage(any(), any());
    }

    @Test
    void getProjectList_emptySearchPagePreservesTotalWithoutAssembly() {
        Page<ProjectSearchResultBO> page = new Page<>(3, 10, 12);
        when(projectMapper.selectSearchPage(any(), any())).thenReturn(page);

        PageResultBO<ProjectListResultBO> result = service.getProjectList(ProjectListParamsBO.builder()
                .orgId(1L).keyword("database").page(new PageParamsBO(3, 10)).build());

        assertThat(result.getList()).isEmpty();
        assertThat(result.getTotal()).isEqualTo(12);
        verify(projectAssembler, never()).assembleList(any(), any());
    }

    @Test
    void getProjectList_blankKeywordKeepsOriginalListQueryAndMetadata() {
        ProjectListParamsBO params = ProjectListParamsBO.builder()
                .orgId(1L).keyword("  ").orderDir(SortDirection.DESC).page(new PageParamsBO(1, 10)).build();
        LambdaQueryWrapper<Project> wrapper = new LambdaQueryWrapper<>();
        Page<Project> page = new Page<>(1, 10, 1);
        Project project = Project.builder().id(1L).metadata("{ \"tags\": [] }").build();
        page.setRecords(List.of(project));
        when(projectQueryBuilder.buildListQuery(params, null)).thenReturn(wrapper);
        when(projectMapper.selectPage(any(), any())).thenReturn(page);
        when(projectAssembler.assembleList(List.of(project), params.getOrgId())).thenReturn(List.of(
                ProjectListResultBO.builder().metadata(project.getMetadata()).build()));

        PageResultBO<ProjectListResultBO> result = service.getProjectList(params);

        assertThat(result.getList().getFirst().getMetadata()).isEqualTo("{ \"tags\": [] }");
        verify(projectMapper, never()).selectSearchPage(any(), any());
    }

    @Test
    void getProjectList_invalidTypeFailsBeforeSearching() {
        when(projectTypeMapper.selectOne(any())).thenReturn(null);

        assertThatThrownBy(() -> service.getProjectList(ProjectListParamsBO.builder()
                .orgId(1L).projectType("不存在").keyword("星海").page(new PageParamsBO(1, 10)).build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode()));
        verify(projectMapper, never()).selectSearchPage(any(), any());
    }

    @Test
    void deleteProject_withoutItems_softDeletes() {
        when(projectMapper.selectById(100L)).thenReturn(enabledProject(2L));

        service.deleteProject(deleteParams(2L));

        verify(projectMapper).deleteById(100L);
    }

    @Test
    void deleteProject_withItems_rejectsAndKeepsProject() {
        when(projectMapper.selectById(100L)).thenReturn(enabledProject(2L));
        when(itemMapper.selectCount(any())).thenReturn(1L);

        assertThatThrownBy(() -> service.deleteProject(deleteParams(2L)))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode());
                    assertThat(ex.getMsg()).isEqualTo(
                            "参数错误，企划已存在项目，请提交删除申请");
                });
        verify(projectMapper, never()).deleteById(any());
    }

    @Test
    void deleteProject_orgAdmin_softDeletesWithoutBecomingCreator() {
        when(projectMapper.selectById(100L)).thenReturn(enabledProject(3L));
        when(orgRbacService.hasPermission(1L, 2L, online.longlian.app.common.enumeration.OrgPermission.PLANNING_OVERRIDE)).thenReturn(true);

        service.deleteProject(deleteParams(2L));

        verify(projectMapper).deleteById(100L);
        verify(projectMapper, never()).update(any(), any());
    }

    @Test
    void deleteProject_orgAdminStillSubmitsReviewWhenItemsExist() {
        when(projectMapper.selectById(100L)).thenReturn(enabledProject(3L));
        when(orgRbacService.hasPermission(1L, 2L, online.longlian.app.common.enumeration.OrgPermission.PLANNING_OVERRIDE)).thenReturn(true);
        when(itemMapper.selectCount(any())).thenReturn(1L);

        assertThatThrownBy(() -> service.deleteProject(deleteParams(2L)))
                .isInstanceOfSatisfying(AppException.class, ex ->
                        assertThat(ex.getMsg()).isEqualTo("参数错误，企划已存在项目，请提交删除申请"));
        verify(projectMapper, never()).deleteById(any());
    }

    @Test
    void getProjectDetail_orgAdminCanManageWithoutBeingCreator() {
        when(projectMapper.selectById(100L)).thenReturn(enabledProject(3L));
        when(orgRbacService.hasPermission(1L, 2L, online.longlian.app.common.enumeration.OrgPermission.PLANNING_OVERRIDE)).thenReturn(true);
        when(projectProgressHandler.computeProgress(100L)).thenReturn(ProjectProgressBO.builder()
                .progressPercent(0).claimedTaskCount(0).pendingTaskCount(0).build());
        when(projectWorkshopMapper.selectCount(any())).thenReturn(0L);

        ProjectDetailResultBO detail = service.getProjectDetail(100L, 2L, 1L);

        assertThat(detail.getIsCreator()).isFalse();
        assertThat(detail.getCanManage()).isTrue();
    }

    @Test
    void deleteProject_nonCreator_rejects() {
        when(projectMapper.selectById(100L)).thenReturn(enabledProject(3L));

        assertThatThrownBy(() -> service.deleteProject(deleteParams(2L)))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());
                    assertThat(ex.getMsg()).isEqualTo("无权操作，仅企划负责人或具备企划代管权限的成员可删除企划");
                });
        verify(projectMapper, never()).deleteById(any());
        verify(itemMapper, never()).selectCount(any());
    }

    @Test
    void deleteProject_disabledProject_rejects() {
        when(projectMapper.selectById(100L)).thenReturn(disabledProject());

        assertThatThrownBy(() -> service.deleteProject(deleteParams(2L)))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.DATA_NOT_EXIT.getCode()));
        verify(projectMapper, never()).deleteById(any());
    }

    @Test
    void deleteProject_withoutItems_deletesAttachmentsAndProject() {
        Project project = enabledProject(2L);
        project.setCoverFileId(11L);
        project.setThumbnailFileId(12L);
        when(projectMapper.selectById(100L)).thenReturn(project);

        service.deleteProject(deleteParams(2L));

        verify(projectAttachmentHandler).deleteProjectAttachments(100L);
        verify(projectMapper).deleteById(100L);
    }

    @Test
    void deleteProjectForReview_deletesAttachmentsAndProject() {
        Project project = enabledProject(2L);
        project.setCoverFileId(11L);
        when(projectMapper.selectById(100L)).thenReturn(project);

        service.deleteProjectForReview(100L, 1L);

        verify(projectAttachmentHandler).deleteProjectAttachments(100L);
        verify(projectMapper).deleteById(100L);
    }

    @Test
    void requireVisibleProject_returnsCreatorForEnabledProject() {
        when(projectMapper.selectById(100L)).thenReturn(enabledProject(2L));

        assertThat(service.requireVisibleProject(new ProjectAccessParamsBO(100L, 1L)).getCreatorId())
                .isEqualTo(2L);
    }

    @Test
    void requireVisibleProject_rejectsForeignOrganization() {
        when(projectMapper.selectById(100L)).thenReturn(enabledProject(2L));

        assertThatThrownBy(() -> service.requireVisibleProject(new ProjectAccessParamsBO(100L, 99L)))
                .isInstanceOfSatisfying(AppException.class,
                        error -> assertThat(error.getCode()).isEqualTo(ResultCode.DATA_NOT_EXIT.getCode()));
    }

    @Test
    void getProjectDetail_reportsWhetherItemsExist() {
        when(projectMapper.selectById(100L)).thenReturn(enabledProject(2L));
        when(projectWorkshopMapper.selectCount(any())).thenReturn(0L);
        when(projectProgressHandler.computeProgress(100L)).thenReturn(ProjectProgressBO.builder()
                .progressPercent(0).claimedTaskCount(0).pendingTaskCount(0).build());
        when(itemMapper.selectCount(any())).thenReturn(2L);

        ProjectDetailResultBO result = service.getProjectDetail(100L, 2L, 1L);

        assertThat(result.getHasItems()).isTrue();
    }

    @Test
    void lockEnabledProject_rejectsForeignOrganization() {
        when(projectMapper.selectByIdForUpdate(100L)).thenReturn(enabledProject(2L));
        assertThatThrownBy(() -> service.lockEnabledProject(new ProjectAccessParamsBO(100L, 99L)))
                .isInstanceOfSatisfying(AppException.class,
                        error -> assertThat(error.getCode()).isEqualTo(ResultCode.DATA_NOT_EXIT.getCode()));
    }

    @Test
    void lockEnabledProject_rejectsDisabledProject() {
        when(projectMapper.selectByIdForUpdate(100L)).thenReturn(disabledProject());
        assertThatThrownBy(() -> service.lockEnabledProject(new ProjectAccessParamsBO(100L, 1L)))
                .isInstanceOfSatisfying(AppException.class,
                        error -> assertThat(error.getCode()).isEqualTo(ResultCode.DATA_NOT_EXIT.getCode()));
    }

    @Test
    void transferLeader_byCurrentLeader_updatesLeaderAndAddsToWorkshop() {
        when(projectMapper.selectByIdForUpdate(100L)).thenReturn(enabledProject(2L));

        service.transferLeader(ProjectTransferLeaderParamsBO.builder()
                .projectId(100L).orgId(1L).operatorId(2L).newLeaderId(5L).build());

        verify(organizationMembershipService).requireAssignableMember(5L, 1L);
        verify(projectMapper).update(any(), any(LambdaUpdateWrapper.class));
        ArgumentCaptor<ProjectWorkshopAddParamsBO> workshopCaptor =
                ArgumentCaptor.forClass(ProjectWorkshopAddParamsBO.class);
        verify(projectProgressHandler).addToWorkshop(workshopCaptor.capture());
        assertThat(workshopCaptor.getValue().getProjectId()).isEqualTo(100L);
        assertThat(workshopCaptor.getValue().getUserId()).isEqualTo(5L);
        assertThat(workshopCaptor.getValue().getOrgId()).isEqualTo(1L);

        ArgumentCaptor<NotificationBatchCreateParamsBO> notifyCaptor =
                ArgumentCaptor.forClass(NotificationBatchCreateParamsBO.class);
        verify(inboxNotificationService).createBatch(notifyCaptor.capture());
        assertThat(notifyCaptor.getValue().getOrgId()).isEqualTo(1L);
        assertThat(notifyCaptor.getValue().getNotifications()).singleElement().satisfies(item -> {
            assertThat(item.getRecipientUserId()).isEqualTo(5L);
            assertThat(item.getKind()).isEqualTo(InboxNotificationKind.PROJECT_LEADER_TRANSFERRED);
            assertThat(item.getSourceId()).isEqualTo(100L);
        });
    }

    @Test
    void transferLeader_byOrgAdmin_updatesLeaderAndAddsToWorkshop() {
        when(projectMapper.selectByIdForUpdate(100L)).thenReturn(enabledProject(2L));
        when(orgRbacService.hasPermission(1L, 9L, online.longlian.app.common.enumeration.OrgPermission.PLANNING_OVERRIDE)).thenReturn(true);

        service.transferLeader(ProjectTransferLeaderParamsBO.builder()
                .projectId(100L).orgId(1L).operatorId(9L).newLeaderId(5L).build());

        verify(organizationMembershipService).requireAssignableMember(5L, 1L);
        verify(projectMapper).update(any(), any(LambdaUpdateWrapper.class));
        verify(projectProgressHandler).addToWorkshop(any());
        verify(inboxNotificationService).createBatch(any());
    }

    @Test
    void transferLeader_byOrgAdminToSelf_skipsSelfNotification() {
        when(projectMapper.selectByIdForUpdate(100L)).thenReturn(enabledProject(2L));
        when(orgRbacService.hasPermission(1L, 9L, online.longlian.app.common.enumeration.OrgPermission.PLANNING_OVERRIDE)).thenReturn(true);

        service.transferLeader(ProjectTransferLeaderParamsBO.builder()
                .projectId(100L).orgId(1L).operatorId(9L).newLeaderId(9L).build());

        verify(inboxNotificationService, never()).createBatch(any());
    }

    @Test
    void transferLeader_sameLeader_throwsParamError() {
        when(projectMapper.selectByIdForUpdate(100L)).thenReturn(enabledProject(2L));

        assertThatThrownBy(() -> service.transferLeader(ProjectTransferLeaderParamsBO.builder()
                .projectId(100L).orgId(1L).operatorId(2L).newLeaderId(2L).build()))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode());
                    assertThat(ex.getMsg()).contains("已是当前企划负责人");
                });

        verify(projectMapper, never()).update(any(), any());
        verify(projectProgressHandler, never()).addToWorkshop(any());
    }

    @Test
    void transferLeader_overrideDisabled_rejectsNonLeaderWithoutCheckingRoles() {
        when(projectMapper.selectByIdForUpdate(100L)).thenReturn(enabledProject(2L));

        assertThatThrownBy(() -> service.transferLeader(ProjectTransferLeaderParamsBO.builder()
                .projectId(100L).orgId(1L).operatorId(9L).newLeaderId(5L).allowAdminOverride(false).build()))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());
                    assertThat(ex.getMsg()).isEqualTo("无权操作，仅企划负责人可转移企划负责人");
                });

        verify(orgRbacService, never()).hasPermission(any(), any(), any());
        verify(projectMapper, never()).update(any(), any());
        verify(inboxNotificationService, never()).createBatch(any());
    }

    @Test
    void transferLeader_nonManager_throwsUnauthorized() {
        when(projectMapper.selectByIdForUpdate(100L)).thenReturn(enabledProject(2L));

        assertThatThrownBy(() -> service.transferLeader(ProjectTransferLeaderParamsBO.builder()
                .projectId(100L).orgId(1L).operatorId(3L).newLeaderId(5L).build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        verify(projectMapper, never()).update(any(), any());
    }

    @Test
    void getProjectDetail_whenTransferred_distinguishesCreatorAndLeader() {
        Project project = Project.builder()
                .id(100L).orgId(1L).creatorId(2L).leaderId(5L).resourceStatus(Status.ENABLED).build();
        when(projectMapper.selectById(100L)).thenReturn(project);
        when(projectProgressHandler.computeProgress(100L)).thenReturn(ProjectProgressBO.builder()
                .progressPercent(0).claimedTaskCount(0).pendingTaskCount(0).build());
        when(projectWorkshopMapper.selectCount(any())).thenReturn(1L);

        ProjectDetailResultBO creatorView = service.getProjectDetail(100L, 2L, 1L);
        assertThat(creatorView.getLeaderId()).isEqualTo(5L);
        assertThat(creatorView.getIsCreator()).isTrue();
        assertThat(creatorView.getIsLeader()).isFalse();
        assertThat(creatorView.getCanManage()).isFalse();

        ProjectDetailResultBO leaderView = service.getProjectDetail(100L, 5L, 1L);
        assertThat(leaderView.getLeaderId()).isEqualTo(5L);
        assertThat(leaderView.getIsCreator()).isFalse();
        assertThat(leaderView.getIsLeader()).isTrue();
        assertThat(leaderView.getCanManage()).isTrue();
    }

    @Test
    void removeFromWorkshop_whenTransferred_blocksNewLeaderAndAllowsOldCreator() {
        Project project = Project.builder()
                .id(100L).orgId(1L).creatorId(2L).leaderId(5L).resourceStatus(Status.ENABLED).build();
        when(projectMapper.selectById(100L)).thenReturn(project);

        assertThatThrownBy(() -> service.removeFromWorkshop(ProjectWorkshopRemoveParamsBO.builder()
                .projectId(100L).orgId(1L).userId(5L).build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        when(claimedTaskLoadService.hasClaimedTasksInProject(any())).thenReturn(false);
        service.removeFromWorkshop(ProjectWorkshopRemoveParamsBO.builder()
                .projectId(100L).orgId(1L).userId(2L).build());
        verify(projectWorkshopMapper).update(any(), any());
    }

    @Test
    void patchProject_keepsUnchangedFieldsAndPublishesRenameEventAndBlocksAdminOverrideWhenDisabled() {
        Project project = Project.builder()
                .id(100L).orgId(1L).typeId(10L)
                .title("旧标题").alias("旧别名").description("旧简介")
                .metadata("{\"tags\":[{\"key\":\"连载\",\"color\":\"blue\"}],\"fields\":[{\"name\":\"作者\",\"value\":\"甲\"}]}")
                .creatorId(2L).leaderId(2L).resourceStatus(Status.ENABLED)
                .build();
        when(projectMapper.selectById(100L)).thenReturn(project);

        assertThatThrownBy(() -> service.patchProject(online.longlian.app.pojo.bo.project.ProjectPatchParamsBO.builder()
                .projectId(100L).orgId(1L).userId(9L).allowAdminOverride(false)
                .title("越权改名").build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
        verify(orgRbacService, never()).hasPermission(any(), any(), any());

        service.patchProject(online.longlian.app.pojo.bo.project.ProjectPatchParamsBO.builder()
                .projectId(100L).orgId(1L).userId(2L).allowAdminOverride(false)
                .title("新标题")
                .customFields(List.of(new online.longlian.app.pojo.bo.project.ProjectCustomFieldBO("作者", "乙")))
                .build());

        verify(projectMapper).update(any(), any());
        verify(eventPublisher).publishEvent(any(online.longlian.app.pojo.bo.common.DeletionTargetRenamedEvent.class));
    }

    private Project enabledProject(Long creatorId) {
        return Project.builder()
                .id(100L)
                .orgId(1L)
                .creatorId(creatorId).leaderId(creatorId)
                .resourceStatus(Status.ENABLED)
                .build();
    }

    private ProjectDeleteParamsBO deleteParams(Long userId) {
        return ProjectDeleteParamsBO.builder().projectId(100L).userId(userId).orgId(1L).build();
    }
}
