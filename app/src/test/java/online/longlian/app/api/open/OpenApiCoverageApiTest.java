package online.longlian.app.api.open;

import online.longlian.app.common.exception.AppException;
import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.util.OpenCursorCodec;
import online.longlian.app.common.util.OpenIdempotencySupport;
import online.longlian.app.pojo.bo.workflow.mytask.MyTaskKeysetParamsBO;
import online.longlian.app.pojo.bo.workflow.mytask.MyTaskRowBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceDetailParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceDetailResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskSubmissionVersionResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskSubmissionVersionsParamsBO;
import online.longlian.app.pojo.bo.open.OpenCursorBO;
import online.longlian.app.pojo.dto.open.OpenProjectListDTO;
import online.longlian.app.pojo.vo.open.OpenSubmissionVersionVO;
import online.longlian.app.pojo.vo.open.OpenTaskDetailVO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.common.properties.OpenApiProperties;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.controller.open.OpenTaskReadController;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.usecase.mytask.MyTaskService;
import online.longlian.app.service.workflow.task.TaskInstanceService;
import online.longlian.app.service.auth.OpenApiKeyService;
import online.longlian.app.controller.open.OpenProjectService;
import online.longlian.app.controller.open.OpenTaskCommandService;
import online.longlian.app.controller.open.OpenTaskQueryService;
import online.longlian.app.infra.ratelimit.OpenApiRateLimitService;
import online.longlian.common.enumeration.IdempotencySource;
import org.junit.jupiter.api.Test;
import org.redisson.api.RRateLimiter;
import org.redisson.api.RedissonClient;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import online.longlian.app.common.filter.OpenApiCachedBodyRequestWrapper;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.notNullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 开放面守护分支的覆盖测试：限流窗口与降级、幂等上下文校验、站内码映射、
 * 任务命令与查询的空态守卫、清理任务手动触发。本类用 @DynamicPropertySource
 * 把限流压到 1 次/分钟，Spring 会为它单独建一个上下文缓存键，不影响其他测试类。
 */
public class OpenApiCoverageApiTest extends BaseApiTest {

    private static final long USER_ID = 26001L;
    private static final long ORG_ID = 27000L;
    private static final long MEMBER_ID = 28000L;

    @DynamicPropertySource
    static void oneRequestPerMinute(DynamicPropertyRegistry registry) {
        registry.add("longlian.open-api.rate-limit-per-minute", () -> "1");
    }

    private String createKey() {
        return createKey(USER_ID, ORG_ID, MEMBER_ID, "coveruser");
    }

    /** 每把密钥独立限流桶；同一用例内多次调用开放面时用独立用户+组织各建一把。 */
    private String createKey(long userId, long orgId, long memberId, String username) {
        createUserWithOrganization(userId, username, "123456", username + "@example.com", memberId, orgId, "ORG_USER");
        useRequestOrg(orgId);
        String token = loginAs(username, "123456");
        Response response = authRequest(token)
                .body(Map.of("name", "覆盖"))
                .post("/app/openapi-keys");
        return response.jsonPath().getString("data.key");
    }

    @Test
    void shouldReturnRateLimitedOnSecondRequestInWindow() {
        String key = createKey();

        given().header("X-Api-Key", key).get("/open/v1/projects").then()
                .statusCode(200)
                .header("X-RateLimit-Limit", equalTo("1"))
                .header("X-RateLimit-Remaining", equalTo("0"));
        given().header("X-Api-Key", key).get("/open/v1/projects").then()
                .statusCode(200)
                .header("X-RateLimit-Limit", equalTo("1"))
                .header("X-RateLimit-Remaining", equalTo("0"))
                .header("Retry-After", equalTo("60"))
                .body("code", equalTo(12));
    }

    @Test
    void shouldRejectCrossEndpointCursorOnMyTasksAndPlaza() {
        String key = createKey();
        String idOnlyCursor = OpenCursorCodec.encode(new OpenCursorBO(1L, null));

        given().header("X-Api-Key", key)
                .queryParam("cursor", idOnlyCursor)
                .get("/open/v1/my-tasks").then()
                .statusCode(200)
                .body("code", equalTo(2));
        given().header("X-Api-Key", createKey(USER_ID + 1, ORG_ID + 1, MEMBER_ID + 1, "coveruser2"))
                .queryParam("cursor", idOnlyCursor)
                .get("/open/v1/task-plaza").then()
                .statusCode(200)
                .body("code", equalTo(2));
    }

    @Test
    void shouldReturnOpenParamErrorForMalformedBody() {
        String key = createKey();

        given().header("X-Api-Key", key).header("X-Idempotency-Key", "cover-malformed")
                .contentType("application/json").body("{bad json")
                .post("/open/v1/files").then()
                .statusCode(200)
                .body("code", equalTo(2));
    }

    @Test
    void shouldReturnStationNotFoundEnvelopeForUnknownStationPath() {
        createUserWithOrganization(USER_ID, "coveruser", "123456", "cover@example.com", MEMBER_ID, ORG_ID, "ORG_USER");
        String token = loginAs("coveruser", "123456");

        given().header("Authorization", "Bearer " + token)
                .header("X-Org-Id", Long.toString(ORG_ID))
                .get("/app/not-exist").then()
                .statusCode(200)
                .body("code", equalTo(4));
    }

    @Test
    void shouldTriggerIdempotencyRecordCleanupTask() {
        String token = createRootAdmin();

        given().header("Authorization", "Bearer " + token)
                .contentType("application/json").body("{}")
                .post("/admin/scheduled-tasks/idempotency-record-cleanup/trigger").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
    }

    @Test
    void shouldCoverProjectsUpdatedSinceFilter() {
        String key = createKey();
        jdbcTemplate.update(
                "INSERT INTO `project` (id, org_id, type_id, title, status, resource_status, creator_id, created_at, updated_at) "
                        + "VALUES (56001, ?, 0, '增量企划', 1, 1, ?, NOW(), NOW())",
                ORG_ID, USER_ID);

        given().header("X-Api-Key", key)
                .queryParam("updatedSince", "2020-01-01 00:00:00")
                .get("/open/v1/projects").then()
                .statusCode(200)
                .body("data.list.size()", greaterThan(0));
    }

    @Test
    void shouldReturnNotFoundForClaimOfMissingInstance() {
        String key = createKey();

        given().header("X-Api-Key", key).header("X-Idempotency-Key", "cover-missing")
                .post("/open/v1/tasks/999999/claim").then()
                .statusCode(200)
                .body("code", equalTo(6));
    }

    @Test
    void shouldDegradeRateLimitWhenRedisUnavailable() {
        RedissonClient broken = mock(RedissonClient.class);
        when(broken.getRateLimiter(anyString())).thenThrow(new RuntimeException("redis down"));

        OpenApiRateLimitService service = new OpenApiRateLimitService(broken, new OpenApiProperties());

        assertThat(service.tryAcquire(1L)).isTrue();
    }

    @Test
    void shouldRejectMissingAndOversizedIdempotencyKey() {
        MockHttpServletRequest missing = new MockHttpServletRequest("POST", "/open/v1/tasks/1/claim");
        assertThatThrownBy(() -> OpenIdempotencySupport.buildParams(missing, IdempotencySource.OPEN_API, 1L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("必须携带");

        MockHttpServletRequest oversized = new MockHttpServletRequest("POST", "/open/v1/tasks/1/claim");
        oversized.addHeader("X-Idempotency-Key", "x".repeat(65));
        assertThatThrownBy(() -> OpenIdempotencySupport.buildParams(oversized, IdempotencySource.OPEN_API, 1L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("过长");

        MockHttpServletRequest noBodyHash = new MockHttpServletRequest("POST", "/open/v1/tasks/1/claim");
        noBodyHash.addHeader("X-Idempotency-Key", "valid-length-key");
        assertThatThrownBy(() -> OpenIdempotencySupport.buildParams(noBodyHash, IdempotencySource.OPEN_API, 1L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("幂等上下文缺失");
    }

    @Test
    void shouldCoverTaskDetailAndVersionNullGuards() {
        TaskInstanceService taskInstanceService = mock(TaskInstanceService.class);
        TaskInstanceMapper taskInstanceMapper = mock(TaskInstanceMapper.class);
        TaskSubmissionMapper taskSubmissionMapper = mock(TaskSubmissionMapper.class);
        ItemMapper itemMapper = mock(ItemMapper.class);
        ProjectMapper projectMapper = mock(ProjectMapper.class);
        online.longlian.app.service.workflow.task.TaskInstanceReadSupport readSupport =
                new online.longlian.app.service.workflow.task.TaskInstanceReadSupport(
                        taskInstanceMapper, taskSubmissionMapper, itemMapper, projectMapper);
        OpenTaskQueryService service = new OpenTaskQueryService(taskInstanceService, readSupport);

        TaskInstance instance = TaskInstance.builder()
                .id(1L).projectId(2L).itemId(3L).itemTaskNodeId(4L).revision(5L)
                .build();
        when(taskInstanceMapper.selectById(1L)).thenReturn(instance);
        when(itemMapper.selectById(3L)).thenReturn(mock(Item.class));
        when(projectMapper.selectById(2L)).thenReturn(mock(Project.class));
        when(taskInstanceMapper.selectItemStageNodeStatuses(anyList())).thenReturn(List.of());
        when(taskSubmissionMapper.countByTaskInstanceId(1L)).thenReturn(0L);

        // 详情：无接取人（assignee null）、未提交（fields null）
        TaskInstanceDetailResultBO unclaimed = new TaskInstanceDetailResultBO();
        unclaimed.setTask(new TaskInstanceDetailResultBO.TaskSummaryResultBO("1", "翻译", 1, "2", null));
        unclaimed.setSubmission(new TaskInstanceDetailResultBO.TaskSubmissionResultBO("not_submitted", null, null));
        when(taskInstanceService.getTaskInstanceDetail(any(TaskInstanceDetailParamsBO.class))).thenReturn(unclaimed);

        OpenTaskDetailVO detail = service.getTaskDetail(1L, ORG_ID);
        assertThat(detail.getSubmission().getValues()).isEmpty();
        assertThat(detail.getAssignee()).isNull();

        // 详情：接取人 ID 为空串、文件字段附件缺失
        TaskInstanceDetailResultBO blankAssignee = new TaskInstanceDetailResultBO();
        blankAssignee.setTask(new TaskInstanceDetailResultBO.TaskSummaryResultBO(
                "1", "翻译", 1, "2", new TaskInstanceDetailResultBO.TaskAssigneeResultBO("", "无名", null)));
        online.longlian.app.pojo.bo.workflow.task.TaskAttachmentResultBO attachment =
                new online.longlian.app.pojo.bo.workflow.task.TaskAttachmentResultBO();
        attachment.setId("7");
        attachment.setName("译稿.txt");
        attachment.setSizeText("1KB");
        blankAssignee.setSubmission(new TaskInstanceDetailResultBO.TaskSubmissionResultBO("submitted", LocalDateTime.now(),
                List.of(new TaskInstanceDetailResultBO.TaskTextFieldResultBO("k", "标签", "text", "内容"),
                        new TaskInstanceDetailResultBO.TaskFileFieldResultBO("f", "附件", "file", attachment),
                        new TaskInstanceDetailResultBO.TaskFileFieldResultBO("f2", "附件2", "file", null))));
        when(taskInstanceService.getTaskInstanceDetail(any(TaskInstanceDetailParamsBO.class))).thenReturn(blankAssignee);

        OpenTaskDetailVO withFile = service.getTaskDetail(1L, ORG_ID);
        assertThat(withFile.getSubmission().getValues()).hasSize(3);

        // 版本列表：无提交人、提交人 ID 为空串
        when(taskInstanceService.listSubmissionVersions(any(TaskSubmissionVersionsParamsBO.class))).thenReturn(List.of(
                TaskSubmissionVersionResultBO.builder().versionNo(1).build(),
                TaskSubmissionVersionResultBO.builder().versionNo(2)
                        .submitter(new TaskSubmissionVersionResultBO.TaskParticipantResultBO("", "无名", null)).build(),
                TaskSubmissionVersionResultBO.builder().versionNo(3)
                        .submitter(new TaskSubmissionVersionResultBO.TaskParticipantResultBO("abc", "乱号", null)).build()));

        List<OpenSubmissionVersionVO> versions = service.listSubmissions(1L, ORG_ID);
        assertThat(versions).hasSize(3);
    }

    @Test
    void shouldConvertDetailWithNullFieldsInController() {
        TaskInstanceService taskInstanceService = mock(TaskInstanceService.class);
        OpenTaskQueryService queryService = mock(OpenTaskQueryService.class);
        OpenTaskReadController controller = new OpenTaskReadController(taskInstanceService, queryService);
        OpenTaskDetailVO expected = new OpenTaskDetailVO();
        expected.setTaskInstanceId(1L);
        expected.setName("翻译");
        expected.setSubmission(new OpenTaskDetailVO.TaskSubmissionVO("not_submitted", null, null));
        when(queryService.getTaskDetail(1L, ORG_ID)).thenReturn(expected);

        var vo = controller.getTaskDetail(new OpenApiPrincipal(9L, USER_ID, ORG_ID), 1L);

        assertThat(vo).isSameAs(expected);
        assertThat(vo.getSubmission().getValues()).isEmpty();
    }

    @Test
    void shouldReturnEmptyMyTasksPageBeyondCursorEnd() {
        TaskInstanceMapper taskInstanceMapper = mock(TaskInstanceMapper.class);
        MyTaskService service = new MyTaskService(taskInstanceMapper, mock(online.longlian.app.mapper.TaskSubmissionMapper.class));

        MyTaskRowBO row = new MyTaskRowBO();
        row.setInstanceId(1L);
        row.setItemId(3L);
        row.setProjectId(2L);
        row.setItemTitle("项目");
        row.setProjectName("企划");
        row.setNodeName("翻译");
        row.setNodeId(4L);
        row.setStageSort(1);
        row.setClaimedAt(LocalDateTime.of(2026, 1, 1, 10, 0));
        row.setRevision(5L);
        when(taskInstanceMapper.selectMyClaimedTasks(anyLong(), anyLong(), anyBoolean())).thenReturn(List.of(row));
        when(taskInstanceMapper.selectItemStageNodeStatuses(anyList())).thenReturn(List.of());

        var page = service.listMyTasksKeyset(new MyTaskKeysetParamsBO(
                USER_ID, ORG_ID, null, LocalDateTime.of(2099, 1, 1, 0, 0), 999L, 20));

        assertThat(page.list()).isEmpty();
        assertThat(page.hasMore()).isFalse();
    }

    @Test
    void shouldReturnEmptyGroupsForUserWithoutActiveMembership() {
        var openApiKeyMapper = mock(online.longlian.app.mapper.OpenApiKeyMapper.class);
        var organizationMapper = mock(online.longlian.app.mapper.OrganizationMapper.class);
        var organizationMemberMapper = mock(online.longlian.app.mapper.OrganizationMemberMapper.class);
        var lockService = mock(online.longlian.app.infra.lock.LockService.class);
        OpenApiProperties properties = new OpenApiProperties();
        OpenApiKeyService service = new OpenApiKeyService(
                openApiKeyMapper, organizationMapper, organizationMemberMapper, lockService, properties,
                Clock.systemDefaultZone());
        when(organizationMemberMapper.selectList(any())).thenReturn(List.of());

        assertThat(service.listGroups(999L)).isEmpty();
    }

    @Test
    void shouldCoverNullResourceInProjectReadUrls() {
        var projectMapper = mock(ProjectMapper.class);
        var projectMaintainerMapper = mock(online.longlian.app.mapper.ProjectMaintainerMapper.class);
        var resourceService = mock(online.longlian.app.infra.storage.ResourceService.class);
        var projectTypeMapper = mock(online.longlian.app.mapper.ProjectTypeMapper.class);
        var userSummaryResolver = mock(online.longlian.app.service.user.UserSummaryResolver.class);
        var planningAccessPolicy = mock(online.longlian.app.service.project.PlanningAccessPolicy.class);
        OpenProjectService service = new OpenProjectService(
                projectMapper, projectMaintainerMapper, resourceService, projectTypeMapper, userSummaryResolver, planningAccessPolicy);

        Project project = Project.builder().id(56002L).orgId(ORG_ID).title("空封面").creatorId(USER_ID)
                .coverFileId(77L).build();
        when(projectMapper.selectList(any())).thenReturn(List.of(project));
        Map<Long, online.longlian.app.pojo.bo.common.ResourceReadUrlGetResultBO> readUrls = new java.util.HashMap<>();
        readUrls.put(77L, null);
        readUrls.put(78L, new online.longlian.app.pojo.bo.common.ResourceReadUrlGetResultBO(
                "https://example.test/78", ORG_ID, "cover/78"));
        when(resourceService.getResourceReadUrls(anyList())).thenReturn(readUrls);

        OpenProjectListDTO dto = new OpenProjectListDTO();
        dto.setLimit(20);
        var page = service.listProjects(USER_ID, ORG_ID, dto);

        assertThat(page.getList()).hasSize(1);
    }

    @Test
    void shouldReturnNotFoundForClaimWhenItemMissingOrForeignOrg() {
        TaskInstanceService taskInstanceService = mock(TaskInstanceService.class);
        TaskInstanceMapper taskInstanceMapper = mock(TaskInstanceMapper.class);
        ItemMapper itemMapper = mock(ItemMapper.class);
        ProjectMapper projectMapper = mock(ProjectMapper.class);
        TaskSubmissionMapper taskSubmissionMapper = mock(TaskSubmissionMapper.class);
        online.longlian.app.service.workflow.task.TaskInstanceReadSupport readSupport =
                new online.longlian.app.service.workflow.task.TaskInstanceReadSupport(
                        taskInstanceMapper, taskSubmissionMapper, itemMapper, projectMapper);
        OpenTaskCommandService service = new OpenTaskCommandService(taskInstanceService, readSupport);

        TaskInstance instance = TaskInstance.builder().id(1L).itemId(3L).projectId(2L).revision(5L).build();
        when(taskInstanceMapper.selectById(1L)).thenReturn(instance);

        // 实例存在但项目条目缺失
        when(itemMapper.selectById(3L)).thenReturn(null);
        assertThatThrownBy(() -> service.claimTask(1L, USER_ID, ORG_ID))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("任务不存在");

        // 条目存在但组织不符，统一 NOT_FOUND 不泄露存在性
        Item existingItem = mock(Item.class);
        when(existingItem.getProjectId()).thenReturn(2L);
        when(itemMapper.selectById(3L)).thenReturn(existingItem);
        when(projectMapper.selectById(2L)).thenReturn(Project.builder().id(2L).orgId(ORG_ID + 1).build());
        assertThatThrownBy(() -> service.claimTask(1L, USER_ID, ORG_ID))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("任务不存在");

        // 提交后回查不到版本记录：整笔回滚语义下的内部一致性守卫
        when(projectMapper.selectById(2L)).thenReturn(Project.builder().id(2L).orgId(ORG_ID)
                .resourceStatus(online.longlian.common.enumeration.Status.ENABLED).build());
        when(taskSubmissionMapper.selectLatestVersionNoForUpdate(1L)).thenReturn(null);
        assertThatThrownBy(() -> service.submitTask(1L, USER_ID, ORG_ID, Map.of()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("提交记录缺失");
    }

    @Test
    void shouldDriveCachedBodyWrapperStreamSurface() throws Exception {
        OpenApiCachedBodyRequestWrapper wrapper = new OpenApiCachedBodyRequestWrapper(
                new MockHttpServletRequest(), "abc".getBytes());
        assertThat(wrapper.getContentLength()).isEqualTo(3);
        assertThat(wrapper.getContentLengthLong()).isEqualTo(3L);

        var stream = wrapper.getInputStream();
        assertThat(stream.isReady()).isTrue();
        stream.setReadListener(null);
        assertThat(stream.isFinished()).isFalse();
        var text = new java.io.BufferedReader(new java.io.InputStreamReader(stream)).read();
        assertThat(text).isNotEqualTo(-1);
        while (stream.read() != -1) {
            // 读完整个缓存流
        }
        assertThat(stream.isFinished()).isTrue();
    }

    @Test
    void shouldReturnEmptyItemsAndMembersPageBeyondCursorEnd() {
        String key = createKey();
        jdbcTemplate.update(
                "INSERT INTO `project` (id, org_id, type_id, title, status, resource_status, creator_id, created_at, updated_at) "
                        + "VALUES (57001, ?, 0, '空项目企划', 1, 1, ?, NOW(), NOW())",
                ORG_ID, USER_ID);
        jdbcTemplate.update(
                "INSERT INTO `project_workshop` (id, project_id, user_id) VALUES (1, 57001, ?)", USER_ID);

        // 企划下没有任何项目
        given().header("X-Api-Key", key)
                .get("/open/v1/projects/57001/items").then()
                .statusCode(200)
                .body("data.list.size()", equalTo(0))
                .body("data.hasMore", equalTo(false));

        // 成员游标越过末尾，第二页为空；密钥直插同组织（createKey 每次新建组织，无法复用本组织）
        jdbcTemplate.update(
                "INSERT INTO `open_api_key` (id, org_id, user_id, name, key_hash, status, created_at, updated_at) "
                        + "VALUES (30001, ?, ?, 'jdbc-key', ?, 1, NOW(), NOW())",
                ORG_ID, USER_ID, "dd2b7ad7919197e24c0b39c81f6e4ac7c25500681da87e37a7b55889d60178dc");
        given().header("X-Api-Key", "oa_cover_jdbc_key")
                .queryParam("cursor", OpenCursorCodec.encode(new OpenCursorBO(USER_ID + 1000, null)))
                .get("/open/v1/projects/57001/members").then()
                .statusCode(200)
                .body("data.list.size()", equalTo(0))
                .body("data.hasMore", equalTo(false));
    }

    @Test
    void shouldCoverNotReadableEnumBranchesAndInternalFallback() {
        var handler = new online.longlian.app.common.handler.GlobalExceptionHandler();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/open/v1/tasks/1/claim");

        // 枚举反序列化失败分支：InvalidFormatException 指向枚举目标
        com.fasterxml.jackson.databind.exc.InvalidFormatException ife =
                mock(com.fasterxml.jackson.databind.exc.InvalidFormatException.class);
        when(ife.getTargetType()).thenReturn((Class) online.longlian.app.common.enumeration.MyTaskBucket.class);
        when(ife.getValue()).thenReturn("BAD");
        var enumResult = handler.handleHttpMessageNotReadableException(
                new org.springframework.http.converter.HttpMessageNotReadableException("解析失败", ife), request);
        assertThat(enumResult.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode());
        assertThat(enumResult.getMsg()).isEqualTo("无效的枚举值: BAD");

        // 消息含 enum 的兜底分支
        var fallbackResult = handler.handleHttpMessageNotReadableException(
                new org.springframework.http.converter.HttpMessageNotReadableException(
                        "cannot deserialize enum", (Throwable) null),
                request);
        assertThat(fallbackResult.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode());
        assertThat(fallbackResult.getMsg()).isEqualTo("无效的枚举值");
    }

    @Test
    void shouldCoverUserServiceImplGuardBranches() {
        var passwordEncoder = mock(org.springframework.security.crypto.password.PasswordEncoder.class);
        var organizationMapper = mock(online.longlian.app.mapper.OrganizationMapper.class);
        var organizationMemberMapper = mock(online.longlian.app.mapper.OrganizationMemberMapper.class);
        var organizationJoinOtpMapper = mock(online.longlian.app.mapper.OrganizationJoinOtpMapper.class);
        var groupApplicationMapper = mock(online.longlian.app.mapper.GroupApplicationMapper.class);
        var resourceService = mock(online.longlian.app.infra.storage.ResourceService.class);
        var userMapper = mock(online.longlian.app.mapper.UserMapper.class);
        var organizationMembershipService = mock(online.longlian.app.service.organization.OrganizationMembershipService.class);
        var otpServiceFactory = mock(online.longlian.app.infra.otp.OTPServiceFactory.class);
        var sessionService = mock(online.longlian.app.service.auth.session.SessionService.class);
        var tokenBlacklistService = mock(online.longlian.app.service.auth.TokenBlacklistService.class);
        var adminReviewNotificationPublisher = mock(online.longlian.app.usecase.notification.AdminReviewNotificationPublisher.class);
        var openApiKeyService = mock(online.longlian.app.service.auth.OpenApiKeyService.class);
        var profileHandler = new online.longlian.app.service.user.UserProfileHandler(
                organizationMapper, organizationMemberMapper, resourceService,
                mock(online.longlian.app.service.rbac.OrgRbacService.class), userMapper,
                organizationMembershipService, online.longlian.app.common.config.JacksonConfig.createObjectMapper());
        var securityHandler = new online.longlian.app.service.user.UserSecurityHandler(
                passwordEncoder, userMapper, otpServiceFactory, sessionService, tokenBlacklistService, openApiKeyService);
        var onboardingHandler = new online.longlian.app.service.user.UserOnboardingHandler(
                passwordEncoder, organizationMapper, organizationMemberMapper, organizationJoinOtpMapper,
                groupApplicationMapper, userMapper, otpServiceFactory,
                org.mockito.Mockito.mock(online.longlian.app.infra.event.DomainEventBus.class),
                Clock.systemDefaultZone(), adminReviewNotificationPublisher,
                mock(online.longlian.app.service.rbac.OrgRoleService.class));
        var service = new online.longlian.app.service.user.UserService(
                profileHandler, securityHandler, onboardingHandler);

        // 改密时用户不存在
        when(userMapper.selectById(4242L)).thenReturn(null);
        assertThatThrownBy(() -> service.changePassword(
                online.longlian.app.pojo.bo.user.UserChangePasswordParamsBO.builder()
                        .userId(4242L).oldPassword("a").newPassword("b").build()))
                .isInstanceOf(online.longlian.app.common.exception.AppException.class);

        // 绑定邮箱时用户不存在
        var emailVerifyService = mock(online.longlian.app.infra.otp.OTPStrategyService.class);
        when(otpServiceFactory.get(online.longlian.common.enumeration.OTPType.EmailVerify))
                .thenReturn(emailVerifyService);
        when(emailVerifyService.getValid(any(online.longlian.app.pojo.bo.common.OTPValidateContextBO.class)))
                .thenReturn(new online.longlian.app.pojo.entity.OneTimePassword());
        assertThatThrownBy(() -> service.bindEmail(
                online.longlian.app.pojo.bo.user.UserBindEmailParamsBO.builder()
                        .userId(4242L).email("bind@example.com").code("A1B2C3").build()))
                .isInstanceOf(online.longlian.app.common.exception.AppException.class);

        // 通知收件人：用户不存在返回 null
        assertThat(service.getEmailNotificationRecipient(4242L)).isNull();

        // displayNames：null 入参、过滤后为空、无昵称回退用户名、无用户回退 ID 字符串
        assertThat(service.displayNames(null)).isEmpty();
        assertThat(service.displayNames(java.util.Arrays.asList((Long) null))).isEmpty();
        online.longlian.app.pojo.entity.User fallback = new online.longlian.app.pojo.entity.User();
        fallback.setId(1L);
        fallback.setNickname("");
        fallback.setUsername("u1");
        when(userMapper.selectList(any())).thenReturn(List.of(fallback));
        assertThat(service.displayNames(List.of(1L, 2L)))
                .containsEntry(1L, "u1")
                .containsEntry(2L, "2");

        // 组织列表：同组织两条成员记录触发合并取左
        online.longlian.app.pojo.entity.OrganizationMember first =
                new online.longlian.app.pojo.entity.OrganizationMember();
        first.setOrgId(7L);
        first.setOrgRole("ORG_USER");
        online.longlian.app.pojo.entity.OrganizationMember second =
                new online.longlian.app.pojo.entity.OrganizationMember();
        second.setOrgId(7L);
        second.setOrgRole("ORG_ADMIN");
        when(organizationMemberMapper.selectList(any())).thenReturn(List.of(first, second));
        online.longlian.app.pojo.entity.Organization organization =
                new online.longlian.app.pojo.entity.Organization();
        organization.setId(7L);
        organization.setName("组织");
        organization.setStatus(online.longlian.common.enumeration.Status.ENABLED);
        when(organizationMapper.selectBatchIds(anyList())).thenReturn(List.of(organization));

        assertThat(service.getMyOrganizations(1L)).hasSize(1);
    }

    @Test
    void shouldCoverItemCompleteRaceAndEmptyStageSorts() {
        var projectMapper = mock(ProjectMapper.class);
        var itemMapper = mock(online.longlian.app.mapper.ItemMapper.class);
        var itemTaskFlowMapper = mock(online.longlian.app.mapper.ItemTaskFlowMapper.class);
        var itemTaskNodeMapper = mock(online.longlian.app.mapper.ItemTaskNodeMapper.class);
        var taskTemplateMapper = mock(online.longlian.app.mapper.TaskTemplateMapper.class);
        var taskTemplateNodeMapper = mock(online.longlian.app.mapper.TaskTemplateNodeMapper.class);
        var baseTaskMapper = mock(online.longlian.app.mapper.BaseTaskMapper.class);
        var taskInstanceMapper = mock(TaskInstanceMapper.class);
        var taskSubmissionMapper = mock(TaskSubmissionMapper.class);
        var itemQueryBuilder = mock(online.longlian.app.service.workflow.item.ItemQueryBuilder.class);
        var itemAssembler = mock(online.longlian.app.service.workflow.item.ItemAssembler.class);
        var projectService = mock(online.longlian.app.service.project.ProjectService.class);
        var organizationMembershipService = mock(online.longlian.app.service.organization.OrganizationMembershipService.class);
        var inboxNotificationService = mock(online.longlian.app.usecase.notification.InboxNotificationService.class);
        var flowInitializer = new online.longlian.app.service.workflow.flow.ItemTaskFlowInitializer(
                itemTaskFlowMapper, itemTaskNodeMapper, taskTemplateMapper, taskTemplateNodeMapper,
                baseTaskMapper, taskInstanceMapper, Clock.systemDefaultZone(), projectService,
                organizationMembershipService, inboxNotificationService,
                new online.longlian.app.service.workflow.task.form.TaskFormService());
        var service = new online.longlian.app.service.workflow.item.ItemService(
                projectMapper, itemMapper, itemTaskFlowMapper, itemTaskNodeMapper, taskTemplateMapper,
                taskInstanceMapper, taskSubmissionMapper, Clock.systemDefaultZone(),
                itemQueryBuilder, itemAssembler, projectService, flowInitializer,
                org.mockito.Mockito.mock(online.longlian.app.infra.event.DomainEventBus.class),
                org.mockito.Mockito.mock(online.longlian.app.service.user.UserSummaryResolver.class),
                org.mockito.Mockito.mock(org.springframework.context.ApplicationEventPublisher.class));

        // 空清单直接返回，不查节点表
        assertThat(service.listItemStageSorts(List.of())).isEmpty();

        // 完成项目时乐观更新落空：回查状态未变，按并发冲突拒绝
        when(projectService.lockEnabledProject(any())).thenReturn(
                online.longlian.app.pojo.bo.project.ProjectAccessResultBO.builder()
                        .creatorId(USER_ID).build());
        Item item = new Item();
        item.setId(6L);
        item.setProjectId(5L);
        item.setStatus(online.longlian.common.enumeration.ItemStatus.IN_PROGRESS);
        when(itemMapper.selectById(6L)).thenReturn(item);
        when(itemTaskFlowMapper.selectOne(any())).thenReturn(new online.longlian.app.pojo.entity.ItemTaskFlow());
        TaskInstance done = new TaskInstance();
        done.setStatus(online.longlian.common.enumeration.TaskInstanceStatus.COMPLETED);
        when(taskInstanceMapper.selectList(any())).thenReturn(List.of(done));
        when(itemMapper.update(any(), any())).thenReturn(0);

        assertThatThrownBy(() -> service.completeProjectItem(
                online.longlian.app.pojo.bo.workflow.item.ItemCompleteParamsBO.builder()
                        .projectId(5L).itemId(6L).orgId(ORG_ID).userId(USER_ID).build()))
                .isInstanceOf(online.longlian.app.common.exception.AppException.class)
                .hasMessageContaining("状态已变化");
    }
}
