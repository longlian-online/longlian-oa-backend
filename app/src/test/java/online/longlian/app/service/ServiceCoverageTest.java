package online.longlian.app.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.common.enumeration.BaseTaskSortBy;
import online.longlian.app.common.enumeration.SortByTime;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.common.enumeration.TaskTemplateSortBy;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.util.JwtUtil;
import online.longlian.app.common.util.PageResults;
import online.longlian.app.infra.lock.LockService;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.mapper.AdminMapper;
import online.longlian.app.mapper.OrganizationMapper;
import online.longlian.app.mapper.TaskTemplateMapper;
import online.longlian.app.mapper.TaskTemplateNodeMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.admin.AdminCreateParamsBO;
import online.longlian.app.pojo.bo.admin.AdminLogoutParamsBO;
import online.longlian.app.pojo.bo.admin.AdminOrganizationIdentityBO;
import online.longlian.app.pojo.bo.admin.AdminOrganizationListParamsBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.project.ProjectListParamsBO;
import online.longlian.app.pojo.bo.project.admin.ProjectAdminListParamsBO;
import online.longlian.app.pojo.bo.workflow.basetask.BaseTaskListParamsBO;
import online.longlian.app.pojo.bo.workflow.template.TaskTemplateListParamsBO;
import online.longlian.app.pojo.entity.Admin;
import online.longlian.app.pojo.entity.BaseTask;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.TaskTemplate;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.service.admin.account.AdminManagementService;
import online.longlian.app.service.admin.organization.OrganizationService;
import online.longlian.app.service.admin.storage.StorageStatsService;
import online.longlian.app.service.auth.TokenBlacklistService;
import online.longlian.app.service.auth.admin.AdminSessionService;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.service.organization.profile.OrgAdminOrganizationService;
import online.longlian.app.service.project.ProjectQueryBuilder;
import online.longlian.app.service.project.ProjectSearchSupport;
import online.longlian.app.service.project.admin.OrgAdminProjectQueryBuilder;
import online.longlian.app.service.user.UserSummaryResolver;
import online.longlian.app.service.workflow.basetask.BaseTaskQueryBuilder;
import online.longlian.app.service.workflow.basetask.BaseTaskService;
import online.longlian.app.service.workflow.task.form.TaskFormService;
import online.longlian.app.service.workflow.template.TaskTemplateAssembler;
import online.longlian.app.service.workflow.template.TaskTemplateHandler;
import online.longlian.app.service.workflow.template.TaskTemplateQueryBuilder;
import online.longlian.app.service.workflow.template.TaskTemplateService;
import online.longlian.app.usecase.notification.AdminReviewNotificationPublisher;
import online.longlian.app.usecase.notification.InboxNotificationService;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ServiceCoverageTest {

    @Mock
    private AdminMapper adminMapper;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private TokenBlacklistService tokenBlacklistService;
    @Mock
    private OrganizationService organizationService;
    @Mock
    private ResourceService resourceService;
    @Mock
    private JwtUtil jwtUtil;
    @Mock
    private OrganizationMapper organizationMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private TaskTemplateMapper taskTemplateMapper;
    @Mock
    private BaseTaskService baseTaskService;
    @Mock
    private TaskTemplateNodeMapper taskTemplateNodeMapper;
    @Mock
    private TaskTemplateQueryBuilder taskTemplateQueryBuilder;
    @Mock
    private TaskTemplateAssembler taskTemplateAssembler;
    @Mock
    private TaskTemplateHandler taskTemplateHandler;
    @Mock
    private LockService lockService;
    @Mock
    private OrganizationMembershipService organizationMembershipService;
    @Mock
    private InboxNotificationService inboxNotificationService;

    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-11-29T10:00:00Z"), ZoneOffset.UTC);

    @BeforeEach
    void initTableInfo() {
        var cfg = new MybatisConfiguration();
        var assistant = new MapperBuilderAssistant(cfg, "");
        TableInfoHelper.initTableInfo(assistant, Project.class);
        TableInfoHelper.initTableInfo(assistant, BaseTask.class);
        TableInfoHelper.initTableInfo(assistant, TaskTemplate.class);
    }

    @Test
    void pageResultsNonEmptyFromOverload() {
        Page<String> page = new Page<>(1, 10);
        page.setTotal(5);
        page.setRecords(List.of("a", "b"));
        PageResultBO<String> result = PageResults.from(page);
        assertThat(result.getList()).containsExactly("a", "b");
        assertThat(result.getTotal()).isEqualTo(5);
    }

    @Test
    void adminManagementServicePermissionGuards() {
        AdminManagementService service = new AdminManagementService(
                adminMapper, passwordEncoder, tokenBlacklistService, fixedClock);
        AdminCreateParamsBO createParams = AdminCreateParamsBO.builder().username("u").password("p").build();

        // create: operator == null
        when(adminMapper.selectById(1L)).thenReturn(null);
        assertThatThrownBy(() -> service.create(createParams, 1L))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());

        // create: non-root operator
        when(adminMapper.selectById(2L)).thenReturn(Admin.builder().id(2L).role("admin").build());
        assertThatThrownBy(() -> service.create(createParams, 2L))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());

        // delete: operator == null
        assertThatThrownBy(() -> service.delete(9L, 1L))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());

        // delete: non-root operator
        assertThatThrownBy(() -> service.delete(9L, 2L))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());

        // delete: self delete (operator is root, target lookup returns non-root to reach self-delete guard)
        when(adminMapper.selectById(3L)).thenReturn(
                Admin.builder().id(3L).role("root").build(),
                Admin.builder().id(3L).role("admin").build());
        assertThatThrownBy(() -> service.delete(3L, 3L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("不能删除自己");
    }

    @Test
    void storageStatsServiceEmptyAndMissingStateBuckets() {
        StorageStatsService service = new StorageStatsService(organizationService, resourceService);
        AdminOrganizationListParamsBO params = new AdminOrganizationListParamsBO(null, null, null, null);

        when(organizationService.pageIdentities(params)).thenReturn(new PageResultBO<>(List.of(), 0L));
        assertThat(service.list(params).getList()).isEmpty();

        when(organizationService.pageIdentities(params)).thenReturn(new PageResultBO<>(
                List.of(new AdminOrganizationIdentityBO(1L, "Org1", online.longlian.common.enumeration.Status.ENABLED)), 1L));
        when(resourceService.summarizeUsage(List.of(1L))).thenReturn(List.of());
        var res = service.list(params);
        assertThat(res.getList()).hasSize(1);
        assertThat(res.getList().get(0).getOccupiedBytes()).isZero();
    }

    @Test
    void adminSessionServiceAndOrgAdminOrganizationServiceGuards() {
        AdminSessionService sessionService = new AdminSessionService(
                adminMapper, passwordEncoder, jwtUtil, tokenBlacklistService, fixedClock);
        assertThatThrownBy(() -> sessionService.logout(AdminLogoutParamsBO.builder().token(null).build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.UNAUTHORIZED.getCode());

        OrgAdminOrganizationService orgService = new OrgAdminOrganizationService(organizationMapper, resourceService);
        when(organizationMapper.selectById(99L)).thenReturn(null);
        assertThatThrownBy(() -> orgService.getOrganizationInfo(99L))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());
    }

    @Test
    void queryBuildersAndSearchSupportAndPreferenceAndResolver() {
        // ProjectQueryBuilder (UPDATE ASC/DESC + CREATE ASC)
        ProjectQueryBuilder pqb = new ProjectQueryBuilder();
        assertThat(pqb.buildListQuery(ProjectListParamsBO.builder()
                .orgId(1L).sortByTime(SortByTime.UPDATE).orderDir(SortDirection.ASC).build(), null)).isNotNull();
        assertThat(pqb.buildListQuery(ProjectListParamsBO.builder()
                .orgId(1L).sortByTime(SortByTime.UPDATE).orderDir(SortDirection.DESC).build(), null)).isNotNull();
        assertThat(pqb.buildListQuery(ProjectListParamsBO.builder()
                .orgId(1L).sortByTime(SortByTime.CREATE).orderDir(SortDirection.ASC).build(), null)).isNotNull();

        // OrgAdminProjectQueryBuilder ASC
        OrgAdminProjectQueryBuilder oqb = new OrgAdminProjectQueryBuilder();
        assertThat(oqb.buildAdminListQuery(ProjectAdminListParamsBO.builder()
                .orgId(1L).orderDir(SortDirection.ASC).build())).isNotNull();

        // ProjectSearchSupport without tags array
        String rawMeta = "{\"other\":\"x\"}";
        assertThat(ProjectSearchSupport.prioritizeMetadata(rawMeta, "[\"$.tags[0]\"]")).isEqualTo(rawMeta);

        // UserSummaryResolver.resolveOne(validId)
        UserSummaryResolver resolver = new UserSummaryResolver(userMapper, resourceService);
        when(userMapper.selectBatchIds(any())).thenReturn(List.of(User.builder().id(7L).nickname("Alice").build()));
        assertThat(resolver.resolveOne(7L).nickname()).isEqualTo("Alice");

        // BaseTaskQueryBuilder CREATED_AT
        BaseTaskQueryBuilder bqb = new BaseTaskQueryBuilder();
        assertThat(bqb.buildListQuery(BaseTaskListParamsBO.builder()
                .orgId(1L).sortBy(BaseTaskSortBy.CREATED_AT).orderDir(SortDirection.ASC).build())).isNotNull();

        // TaskTemplateQueryBuilder CREATED_AT
        TaskTemplateQueryBuilder tqb = new TaskTemplateQueryBuilder();
        assertThat(tqb.buildListQuery(TaskTemplateListParamsBO.builder()
                .orgId(1L).sortBy(TaskTemplateSortBy.CREATED_AT).orderDir(SortDirection.ASC).build())).isNotNull();
    }

    @Test
    void taskFormDraftUndefinedFieldAndTaskTemplateWrongOrgAndNotificationPublisherNullSource() {
        TaskFormService formService = new TaskFormService();
        var fields = formService.parseFields("[{\"key\":\"note\",\"label\":\"备注\",\"type\":\"text\",\"required\":false,\"options\":[]}]");
        assertThatThrownBy(() -> formService.validateDraftValues(fields, Map.of("unknown", "x")))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("未定义字段");

        TaskTemplateService templateService = new TaskTemplateService(
                taskTemplateMapper, baseTaskService, taskTemplateNodeMapper, fixedClock,
                taskTemplateQueryBuilder, taskTemplateAssembler, taskTemplateHandler, lockService);
        when(taskTemplateMapper.selectById(10L)).thenReturn(TaskTemplate.builder().id(10L).orgId(2L).build());
        assertThatThrownBy(() -> templateService.getTaskTemplateDetail(10L, 1L))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());

        AdminReviewNotificationPublisher publisher = new AdminReviewNotificationPublisher(
                organizationMembershipService, inboxNotificationService);
        assertThatThrownBy(() -> publisher.publish(1L, InboxNotificationKind.JOIN_APPLICATION, null, LocalDateTime.now()))
                .isInstanceOf(IllegalStateException.class);
    }
}
