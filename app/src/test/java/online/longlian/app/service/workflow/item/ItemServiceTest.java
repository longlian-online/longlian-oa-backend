package online.longlian.app.service.workflow.item;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.BaseTaskMapper;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ItemTaskFlowMapper;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.pojo.entity.TaskSubmission;
import online.longlian.app.mapper.TaskTemplateMapper;
import online.longlian.app.mapper.TaskTemplateNodeMapper;
import online.longlian.app.pojo.bo.workflow.item.ItemCreateParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemNodeCreateParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationBatchCreateParamsBO;
import online.longlian.app.pojo.bo.project.workshop.ProjectWorkshopAddParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemDeleteParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemListParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemReorderParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemSortUpdateBO;
import online.longlian.app.pojo.bo.project.ProjectAccessResultBO;
import online.longlian.app.service.workflow.flow.ItemTaskFlowInitializer;
import online.longlian.app.service.workflow.task.form.TaskFormService;
import online.longlian.app.usecase.notification.InboxNotificationService;
import online.longlian.app.service.project.ProjectService;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.pojo.bo.workflow.item.ItemCompleteParamsBO;
import online.longlian.common.enumeration.InboxNotificationKind;
import online.longlian.app.pojo.entity.BaseTask;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.ItemTaskFlow;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.entity.TaskTemplate;
import online.longlian.app.pojo.entity.TaskTemplateNode;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.common.enumeration.ItemStatus;
import online.longlian.common.enumeration.Status;
import online.longlian.common.enumeration.TaskInstanceStatus;
import online.longlian.common.enumeration.TaskTemplateScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ItemServiceTest {

    @Mock private ProjectMapper projectMapper;
    @Mock private ItemMapper itemMapper;
    @Mock private ItemTaskFlowMapper itemTaskFlowMapper;
    @Mock private ItemTaskNodeMapper itemTaskNodeMapper;
    @Mock private TaskTemplateMapper taskTemplateMapper;
    @Mock private TaskTemplateNodeMapper taskTemplateNodeMapper;
    @Mock private BaseTaskMapper baseTaskMapper;
    @Mock private TaskInstanceMapper taskInstanceMapper;
    @Mock private TaskSubmissionMapper taskSubmissionMapper;
    @Mock private ItemQueryBuilder itemQueryBuilder;
    @Mock private ItemAssembler itemAssembler;
    @Mock private ProjectService projectService;
    @Mock private OrganizationMembershipService organizationMembershipService;
    @Mock private InboxNotificationService inboxNotificationService;
    @Mock private org.springframework.context.ApplicationEventPublisher eventPublisher;

    private ItemService service;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskSubmission.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Item.class);
        ItemTaskFlowInitializer flowInitializer = new ItemTaskFlowInitializer(
                itemTaskFlowMapper, itemTaskNodeMapper, taskTemplateMapper, taskTemplateNodeMapper,
                baseTaskMapper, taskInstanceMapper, Clock.systemUTC(), projectService,
                organizationMembershipService, inboxNotificationService, new TaskFormService());
        service = new ItemService(projectMapper, itemMapper, itemTaskFlowMapper, itemTaskNodeMapper,
                taskTemplateMapper, taskInstanceMapper, taskSubmissionMapper, Clock.systemUTC(),
                itemQueryBuilder, itemAssembler, projectService, flowInitializer,
                org.mockito.Mockito.mock(online.longlian.app.infra.event.DomainEventBus.class),
                org.mockito.Mockito.mock(online.longlian.app.service.user.UserSummaryResolver.class),
                eventPublisher);
        lenient().when(taskSubmissionMapper.selectItemIdsWithSubmissionHistory(any())).thenReturn(List.of());
        lenient().when(projectService.lockEnabledProject(any())).thenReturn(new ProjectAccessResultBO(1L));
    }

    @Test
    void listProjectItems_disabledProject_throwsNotFound() {
        when(projectMapper.selectById(1L)).thenReturn(disabledProject());
        ItemListParamsBO params = ItemListParamsBO.builder().projectId(1L).orgId(1L).build();

        assertThatThrownBy(() -> service.listProjectItems(params)).isInstanceOf(AppException.class);
        verify(itemMapper, never()).selectPage(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void createProjectItem_disabledProject_throwsNotFound() {
        when(projectService.lockEnabledProject(any())).thenThrow(new AppException(ResultCode.DATA_NOT_EXIT));
        ItemCreateParamsBO params = ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目").build();

        assertThatThrownBy(() -> service.createProjectItem(params)).isInstanceOf(AppException.class);
        verify(taskTemplateMapper, never()).selectById(1L);
    }

    @Test
    void createProjectItem_createsEveryInstancePending() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskTemplate.class);
        when(taskTemplateMapper.selectById(1L)).thenReturn(
                TaskTemplate.builder().id(1L).name("模板").status(Status.ENABLED)
                        .scope(TaskTemplateScope.ORGANIZATION).orgId(1L).build());
        when(taskTemplateNodeMapper.selectList(any())).thenReturn(List.of(
                TaskTemplateNode.builder().id(11L).baseTaskId(22L).sort(1).parallelSort(1).build(),
                TaskTemplateNode.builder().id(12L).baseTaskId(21L).sort(2).parallelSort(1).build(),
                TaskTemplateNode.builder().id(13L).baseTaskId(22L).sort(3).parallelSort(1).build()));
        when(baseTaskMapper.selectList(any())).thenReturn(List.of(
                BaseTask.builder().id(21L).orgId(1L).name("绘制").status(Status.ENABLED).metaSchema("[]").build(),
                BaseTask.builder().id(22L).orgId(1L).name("翻译").status(Status.ENABLED).metaSchema("[]").build()));

        var result = service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目")
                .nodes(List.of(
                        node(22L, 1, 1, null, null),
                        node(21L, 2, 1, null, null),
                        node(22L, 3, 1, null, null)))
                .build());

        assertThat(result.nodes()).hasSize(3);
        assertThat(result.nodes()).extracting(n -> n.baseTaskId()).containsExactly(22L, 21L, 22L);
        assertThat(result.nodes()).extracting(n -> n.name()).containsExactly("翻译", "绘制", "翻译");
        assertThat(result.nodes()).extracting(n -> n.taskStatus())
                .containsExactly(TaskInstanceStatus.PENDING, TaskInstanceStatus.PENDING, TaskInstanceStatus.PENDING);
        assertThat(result.nodes()).extracting(n -> n.revision()).containsExactly(0L, 0L, 0L);

        ArgumentCaptor<TaskInstance> captor = ArgumentCaptor.forClass(TaskInstance.class);
        verify(taskInstanceMapper, times(3)).insert(captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(instance -> {
            assertThat(instance.getStatus()).isEqualTo(TaskInstanceStatus.PENDING);
            assertThat(instance.getAssigneeId()).isNull();
        });
        ArgumentCaptor<ItemTaskNode> nodes = ArgumentCaptor.forClass(ItemTaskNode.class);
        verify(itemTaskNodeMapper, times(3)).insert(nodes.capture());
        assertThat(nodes.getAllValues()).extracting(ItemTaskNode::getBaseTaskId).containsExactly(22L, 21L, 22L);
        assertThat(nodes.getAllValues()).extracting(ItemTaskNode::getName).containsExactly("翻译", "绘制", "翻译");
        ArgumentCaptor<Item> created = ArgumentCaptor.forClass(Item.class);
        verify(itemMapper).insert(created.capture());
        assertThat(created.getValue().getStatus()).isEqualTo(ItemStatus.IN_PROGRESS);
    }

    @Test
    void createProjectItem_lockedBaseTaskDisappears_rejectsWithoutPersisting() {
        when(taskTemplateMapper.selectById(1L)).thenReturn(
                TaskTemplate.builder().id(1L).name("模板").status(Status.ENABLED)
                        .scope(TaskTemplateScope.ORGANIZATION).orgId(1L).build());
        when(taskTemplateNodeMapper.selectList(any())).thenReturn(List.of(
                TaskTemplateNode.builder().id(11L).baseTaskId(22L).sort(2).parallelSort(1).build(),
                TaskTemplateNode.builder().id(12L).baseTaskId(21L).sort(1).parallelSort(1).build()));
        when(baseTaskMapper.selectList(any()))
                .thenReturn(List.of(BaseTask.builder().id(21L).name("绘制").status(Status.ENABLED).metaSchema("[]").build()));

        assertThatThrownBy(() -> service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目")
                .nodes(List.of(node(22L, 1, 1, null, null), node(21L, 2, 1, null, null)))
                .build()))
                .isInstanceOf(AppException.class)
                .extracting(error -> ((AppException) error).getCode())
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());

        verify(itemMapper, never()).insert(any(Item.class));
        verifyNoInteractions(itemTaskFlowMapper, itemTaskNodeMapper, taskInstanceMapper);
        verify(taskTemplateMapper, never()).update(isNull(), any());
    }

    @Test
    void createProjectItem_disabledBaseTask_copiesCurrentDefinitionAndCreatesPendingInstance() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskTemplate.class);
        when(taskTemplateMapper.selectById(1L)).thenReturn(
                TaskTemplate.builder().id(1L).name("模板").status(Status.ENABLED)
                        .scope(TaskTemplateScope.ORGANIZATION).orgId(1L).build());
        when(taskTemplateNodeMapper.selectList(any())).thenReturn(List.of(
                TaskTemplateNode.builder().id(11L).baseTaskId(22L).sort(1).parallelSort(1).build(),
                TaskTemplateNode.builder().id(12L).baseTaskId(21L).sort(2).parallelSort(1).build()));
        String latestSchema = "[{\"key\":\"latest\",\"label\":\"最新字段\",\"type\":\"text\",\"required\":false,\"options\":[]}]";
        when(baseTaskMapper.selectList(any())).thenReturn(List.of(
                BaseTask.builder().id(21L).orgId(1L).name("禁用后的最新名称").status(Status.DISABLED)
                        .metaSchema(latestSchema).build(),
                BaseTask.builder().id(22L).orgId(1L).name("启用任务").status(Status.ENABLED).metaSchema("[]").build()));

        var created = service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目")
                .nodes(List.of(node(22L, 1, 1, null, null), node(21L, 2, 1, null, null)))
                .build());

        assertThat(created.nodes().get(1).submitFields()).singleElement().satisfies(field -> {
            assertThat(field.key()).isEqualTo("latest");
            assertThat(field.label()).isEqualTo("最新字段");
            assertThat(field.type()).isEqualTo("text");
            assertThat(field.required()).isFalse();
            assertThat(field.options()).isEmpty();
        });
        ArgumentCaptor<ItemTaskNode> nodes = ArgumentCaptor.forClass(ItemTaskNode.class);
        verify(itemTaskNodeMapper, times(2)).insert(nodes.capture());
        assertThat(nodes.getAllValues()).extracting(ItemTaskNode::getName)
                .containsExactly("启用任务", "禁用后的最新名称");
        assertThat(nodes.getAllValues()).extracting(ItemTaskNode::getMetaSchema)
                .containsExactly("[]", latestSchema);
        ArgumentCaptor<TaskInstance> instances = ArgumentCaptor.forClass(TaskInstance.class);
        verify(taskInstanceMapper, times(2)).insert(instances.capture());
        assertThat(instances.getAllValues()).allSatisfy(instance ->
                assertThat(instance.getStatus()).isEqualTo(TaskInstanceStatus.PENDING));
    }


    @Test
    void createProjectItem_orgTemplateFromOtherOrg_rejects() {
        when(taskTemplateMapper.selectById(1L)).thenReturn(
                TaskTemplate.builder().id(1L).name("外组织模板").status(Status.ENABLED)
                        .scope(TaskTemplateScope.ORGANIZATION).orgId(99L).build());

        assertThatThrownBy(() -> service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目").build()))
                .isInstanceOf(AppException.class)
                .extracting(error -> ((AppException) error).getCode())
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());

        verify(itemMapper, never()).insert(any(Item.class));
        verify(taskTemplateMapper, never()).update(isNull(), any());
        verifyNoInteractions(itemTaskFlowMapper, itemTaskNodeMapper, taskInstanceMapper);
    }

    @Test
    void createProjectItem_othersPersonalTemplate_rejects() {
        when(taskTemplateMapper.selectById(1L)).thenReturn(
                TaskTemplate.builder().id(1L).name("他人个人模板").status(Status.ENABLED)
                        .scope(TaskTemplateScope.PERSONAL).orgId(1L).creatorId(99L).build());

        assertThatThrownBy(() -> service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目").build()))
                .isInstanceOf(AppException.class)
                .extracting(error -> ((AppException) error).getCode())
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());

        verify(itemMapper, never()).insert(any(Item.class));
        verify(taskTemplateMapper, never()).update(isNull(), any());
        verifyNoInteractions(itemTaskFlowMapper, itemTaskNodeMapper, taskInstanceMapper);
    }

    @Test
    void createProjectItem_unknownTemplateScope_rejects() {
        when(taskTemplateMapper.selectById(1L)).thenReturn(
                TaskTemplate.builder().id(1L).name("无作用域").status(Status.ENABLED).scope(null).build());

        assertThatThrownBy(() -> service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目").build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("任务模板作用域无效");

        verify(itemMapper, never()).insert(any(Item.class));
        verifyNoInteractions(taskTemplateNodeMapper, itemTaskFlowMapper, itemTaskNodeMapper, taskInstanceMapper);
    }

    @Test
    void createProjectItem_ownPersonalTemplate_succeeds() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskTemplate.class);
        when(taskTemplateMapper.selectById(1L)).thenReturn(
                TaskTemplate.builder().id(1L).name("我的个人模板").status(Status.ENABLED)
                        .scope(TaskTemplateScope.PERSONAL).orgId(1L).creatorId(1L).build());
        when(taskTemplateNodeMapper.selectList(any())).thenReturn(List.of(
                TaskTemplateNode.builder().id(11L).baseTaskId(22L).sort(1).parallelSort(1).build()));
        when(baseTaskMapper.selectList(any())).thenReturn(List.of(
                BaseTask.builder().id(22L).orgId(1L).name("启用任务").status(Status.ENABLED).metaSchema("[]").build()));
        when(itemMapper.selectOne(any())).thenReturn(Item.builder().sort(40L).build());

        service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目")
                .nodes(List.of(node(22L, 1, 1, null, null)))
                .build());

        ArgumentCaptor<Item> created = ArgumentCaptor.forClass(Item.class);
        verify(itemMapper).insert(created.capture());
        assertThat(created.getValue().getSort()).isEqualTo(41L);
        verify(taskTemplateMapper).update(isNull(), any());
    }

    @Test
    void createProjectItem_draftAssignsChosenNodesAndLeavesOthersPending() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskTemplate.class);
        when(taskTemplateMapper.selectById(1L)).thenReturn(
                TaskTemplate.builder().id(1L).name("模板").status(Status.ENABLED)
                        .scope(TaskTemplateScope.ORGANIZATION).orgId(1L).build());
        when(taskTemplateNodeMapper.selectList(any())).thenReturn(List.of(
                TaskTemplateNode.builder().id(11L).baseTaskId(22L).sort(1).parallelSort(1).build(),
                TaskTemplateNode.builder().id(12L).baseTaskId(21L).sort(2).parallelSort(1).build()));
        when(baseTaskMapper.selectList(any())).thenReturn(List.of(
                BaseTask.builder().id(22L).orgId(1L).name("翻译").status(Status.ENABLED).metaSchema("[]").build(),
                BaseTask.builder().id(23L).orgId(1L).name("嵌字").status(Status.ENABLED).metaSchema("[]").build()));
        when(taskInstanceMapper.insert(any(TaskInstance.class))).thenAnswer(invocation -> {
            TaskInstance instance = invocation.getArgument(0);
            instance.setId(instance.getAssigneeId() == null ? 501L : 500L);
            return 1;
        });

        service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("第一话")
                .nodes(List.of(
                        node(22L, 1, 2, "翻译乙", null),
                        node(22L, 1, 1, "  翻译甲  ", 8L),
                        node(23L, 3, 1, "", null)))
                .build());

        ArgumentCaptor<ItemTaskNode> nodes = ArgumentCaptor.forClass(ItemTaskNode.class);
        verify(itemTaskNodeMapper, times(3)).insert(nodes.capture());
        assertThat(nodes.getAllValues()).extracting(ItemTaskNode::getName).containsExactly("翻译甲", "翻译乙", "嵌字");
        assertThat(nodes.getAllValues()).extracting(ItemTaskNode::getSort).containsExactly(1, 1, 2);
        assertThat(nodes.getAllValues()).extracting(ItemTaskNode::getParallelSort).containsExactly(1, 2, 1);
        ArgumentCaptor<TaskInstance> instances = ArgumentCaptor.forClass(TaskInstance.class);
        verify(taskInstanceMapper, times(3)).insert(instances.capture());
        assertThat(instances.getAllValues()).extracting(TaskInstance::getStatus)
                .containsExactly(TaskInstanceStatus.CLAIMED, TaskInstanceStatus.PENDING, TaskInstanceStatus.PENDING);
        assertThat(instances.getAllValues()).extracting(TaskInstance::getAssigneeId).containsExactly(8L, null, null);
        assertThat(instances.getAllValues().get(0).getClaimedAt()).isNotNull();
        verify(organizationMembershipService).requireAssignableMember(8L, 1L);
        verify(projectService).addToWorkshop(any(ProjectWorkshopAddParamsBO.class));
        ArgumentCaptor<NotificationBatchCreateParamsBO> notifications =
                ArgumentCaptor.forClass(NotificationBatchCreateParamsBO.class);
        verify(inboxNotificationService).createBatch(notifications.capture());
        assertThat(notifications.getValue().getNotifications()).hasSize(1);
        assertThat(notifications.getValue().getNotifications().get(0).getKind()).isEqualTo(InboxNotificationKind.TASK_ASSIGNED);
        assertThat(notifications.getValue().getNotifications().get(0).getRecipientUserId()).isEqualTo(8L);
        assertThat(notifications.getValue().getNotifications().get(0).getSourceId()).isEqualTo(500L);
    }

    @Test
    void createProjectItem_draftRejectsExtraDisabledTaskWithoutPersisting() {
        when(taskTemplateMapper.selectById(1L)).thenReturn(
                TaskTemplate.builder().id(1L).name("模板").status(Status.ENABLED)
                        .scope(TaskTemplateScope.ORGANIZATION).orgId(1L).build());
        when(taskTemplateNodeMapper.selectList(any())).thenReturn(List.of(
                TaskTemplateNode.builder().id(11L).baseTaskId(22L).sort(1).parallelSort(1).build()));
        when(baseTaskMapper.selectList(any())).thenReturn(List.of(
                BaseTask.builder().id(22L).orgId(1L).name("翻译").status(Status.DISABLED).metaSchema("[]").build()));

        assertThatThrownBy(() -> service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目")
                .nodes(List.of(node(22L, 1, 1, "翻译", null), node(22L, 2, 1, "再译", null)))
                .build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("任务不存在或已禁用");
        verify(itemMapper, never()).insert(any(Item.class));
        verifyNoInteractions(organizationMembershipService, inboxNotificationService);
    }

    @Test
    void createProjectItem_draftKeepsDisabledTaskAlreadyOnTemplate() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskTemplate.class);
        when(taskTemplateMapper.selectById(1L)).thenReturn(
                TaskTemplate.builder().id(1L).name("模板").status(Status.ENABLED)
                        .scope(TaskTemplateScope.ORGANIZATION).orgId(1L).build());
        when(taskTemplateNodeMapper.selectList(any())).thenReturn(List.of(
                TaskTemplateNode.builder().id(11L).baseTaskId(22L).sort(1).parallelSort(1).build()));
        when(baseTaskMapper.selectList(any())).thenReturn(List.of(
                BaseTask.builder().id(22L).orgId(1L).name("停用翻译").status(Status.DISABLED).metaSchema("[]").build()));

        service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目")
                .nodes(List.of(node(22L, 1, 1, null, null)))
                .build());

        ArgumentCaptor<ItemTaskNode> nodes = ArgumentCaptor.forClass(ItemTaskNode.class);
        verify(itemTaskNodeMapper).insert(nodes.capture());
        assertThat(nodes.getValue().getName()).isEqualTo("停用翻译");
        verifyNoInteractions(inboxNotificationService);
    }

    @Test
    void createProjectItem_draftRejectsAssigneeBeforePersisting() {
        when(taskTemplateMapper.selectById(1L)).thenReturn(
                TaskTemplate.builder().id(1L).name("模板").status(Status.ENABLED)
                        .scope(TaskTemplateScope.ORGANIZATION).orgId(1L).build());
        when(taskTemplateNodeMapper.selectList(any())).thenReturn(List.of(
                TaskTemplateNode.builder().id(11L).baseTaskId(22L).sort(1).parallelSort(1).build()));
        when(baseTaskMapper.selectList(any())).thenReturn(List.of(
                BaseTask.builder().id(22L).orgId(1L).name("翻译").status(Status.ENABLED).metaSchema("[]").build()));
        when(organizationMembershipService.requireAssignableMember(9L, 1L))
                .thenThrow(new AppException(ResultCode.PARAM_ERROR, "所选组员不是当前组织成员"));

        assertThatThrownBy(() -> service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目")
                .nodes(List.of(node(22L, 1, 1, "翻译", 9L)))
                .build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("所选组员不是当前组织成员");
        verify(itemMapper, never()).insert(any(Item.class));
        verifyNoInteractions(inboxNotificationService);
    }

    @Test
    void createProjectItem_draftNotifiesEachTaskButJoinsWorkshopOnce() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskTemplate.class);
        when(taskTemplateMapper.selectById(1L)).thenReturn(
                TaskTemplate.builder().id(1L).name("模板").status(Status.ENABLED)
                        .scope(TaskTemplateScope.ORGANIZATION).orgId(1L).build());
        when(taskTemplateNodeMapper.selectList(any())).thenReturn(List.of(
                TaskTemplateNode.builder().id(11L).baseTaskId(null).sort(1).parallelSort(1).build(),
                TaskTemplateNode.builder().id(12L).baseTaskId(22L).sort(2).parallelSort(1).build()));
        when(baseTaskMapper.selectList(any())).thenReturn(List.of(
                BaseTask.builder().id(22L).orgId(1L).name("翻译").status(Status.ENABLED).metaSchema("[]").build()));
        when(itemMapper.selectOne(any())).thenReturn(Item.builder().sort(4L).build());
        when(taskInstanceMapper.insert(any(TaskInstance.class))).thenAnswer(invocation -> {
            invocation.<TaskInstance>getArgument(0).setId(700L);
            return 1;
        });

        service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目")
                .nodes(List.of(node(22L, 1, 1, "甲", 8L), node(22L, 1, 2, "乙", 8L)))
                .build());

        ArgumentCaptor<Item> created = ArgumentCaptor.forClass(Item.class);
        verify(itemMapper).insert(created.capture());
        assertThat(created.getValue().getSort()).isEqualTo(5L);
        verify(projectService, times(1)).addToWorkshop(any(ProjectWorkshopAddParamsBO.class));
        ArgumentCaptor<NotificationBatchCreateParamsBO> notifications =
                ArgumentCaptor.forClass(NotificationBatchCreateParamsBO.class);
        verify(inboxNotificationService).createBatch(notifications.capture());
        assertThat(notifications.getValue().getActorUserId()).isEqualTo(1L);
        assertThat(notifications.getValue().getNotifications()).hasSize(2);
    }

    @Test
    void createProjectItem_draftSkipsNotificationWhenPreAssigningToCreator() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskTemplate.class);
        when(taskTemplateMapper.selectById(1L)).thenReturn(
                TaskTemplate.builder().id(1L).name("模板").status(Status.ENABLED)
                        .scope(TaskTemplateScope.ORGANIZATION).orgId(1L).build());
        when(taskTemplateNodeMapper.selectList(any())).thenReturn(List.of(
                TaskTemplateNode.builder().id(11L).baseTaskId(22L).sort(1).parallelSort(1).build()));
        when(baseTaskMapper.selectList(any())).thenReturn(List.of(
                BaseTask.builder().id(22L).orgId(1L).name("翻译").status(Status.ENABLED).metaSchema("[]").build()));
        when(taskInstanceMapper.insert(any(TaskInstance.class))).thenAnswer(invocation -> {
            invocation.<TaskInstance>getArgument(0).setId(701L);
            return 1;
        });

        service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目")
                .nodes(List.of(node(22L, 1, 1, "翻译", 1L)))
                .build());

        verify(projectService, times(1)).addToWorkshop(any(ProjectWorkshopAddParamsBO.class));
        verifyNoInteractions(inboxNotificationService);
    }

    @Test
    void createProjectItem_draftRejectsTaskFromAnotherOrganization() {
        when(taskTemplateMapper.selectById(1L)).thenReturn(
                TaskTemplate.builder().id(1L).name("模板").status(Status.ENABLED)
                        .scope(TaskTemplateScope.ORGANIZATION).orgId(1L).build());
        when(taskTemplateNodeMapper.selectList(any())).thenReturn(List.of());
        when(baseTaskMapper.selectList(any())).thenReturn(List.of(
                BaseTask.builder().id(22L).orgId(2L).name("外组织").status(Status.ENABLED).metaSchema("[]").build()));

        assertThatThrownBy(() -> service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目")
                .nodes(List.of(node(22L, 1, 1, "翻译", null)))
                .build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("无权引用该任务");
        verify(itemMapper, never()).insert(any(Item.class));
    }

    @Test
    void createProjectItem_draftRejectsEmptyNodesAndInvalidPositionAndLongName() {
        when(taskTemplateMapper.selectById(1L)).thenReturn(
                TaskTemplate.builder().id(1L).name("模板").status(Status.ENABLED)
                        .scope(TaskTemplateScope.ORGANIZATION).orgId(1L).build());
        when(taskTemplateNodeMapper.selectList(any())).thenReturn(List.of());

        assertThatThrownBy(() -> service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目").build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("请至少添加一个任务节点");
        assertThatThrownBy(() -> service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目")
                .nodes(List.of())
                .build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("请至少添加一个任务节点");
        assertThatThrownBy(() -> service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目")
                .nodes(List.of(node(22L, 0, 1, "翻译", null)))
                .build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("流程位置无效");
        assertThatThrownBy(() -> service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目")
                .nodes(List.of(node(22L, 1, 1, "名".repeat(101), null)))
                .build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("节点名称不能超过 100 个字符");
        verify(itemMapper, never()).insert(any(Item.class));
    }

    private static ItemNodeCreateParamsBO node(Long baseTaskId, int sort, int parallelSort, String name, Long assigneeId) {
        return ItemNodeCreateParamsBO.builder()
                .baseTaskId(baseTaskId).sort(sort).parallelSort(parallelSort).name(name).assigneeId(assigneeId).build();
    }

    @Test
    void createProjectItem_baseTaskFromAnotherOrganization_rejectsWithoutCopyingName() {
        when(taskTemplateMapper.selectById(1L)).thenReturn(
                TaskTemplate.builder().id(1L).name("模板").status(Status.ENABLED)
                        .scope(TaskTemplateScope.ORGANIZATION).orgId(1L).build());
        when(taskTemplateNodeMapper.selectList(any())).thenReturn(List.of(
                TaskTemplateNode.builder().id(11L).baseTaskId(22L).sort(1).parallelSort(1).build(),
                TaskTemplateNode.builder().id(12L).baseTaskId(21L).sort(2).parallelSort(1).build()));
        when(baseTaskMapper.selectList(any())).thenReturn(List.of(
                BaseTask.builder().id(21L).orgId(1L).name("绘制").status(Status.ENABLED).metaSchema("[]").build(),
                BaseTask.builder().id(22L).orgId(2L).name("组织B机密任务").status(Status.ENABLED).metaSchema("[{\"key\":\"secret\"}]").build()));

        assertThatThrownBy(() -> service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("项目")
                .nodes(List.of(node(22L, 1, 1, null, null), node(21L, 2, 1, null, null)))
                .build()))
                .isInstanceOf(AppException.class)
                .extracting(error -> ((AppException) error).getCode())
                .isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());

        verify(itemMapper, never()).insert(any(Item.class));
        verifyNoInteractions(itemTaskFlowMapper, itemTaskNodeMapper, taskInstanceMapper);
        verify(taskTemplateMapper, never()).update(isNull(), any());
    }


    @Test
    void deleteProjectItemForReview_alreadyDeleted_rejectsRepeatOperation() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Item.class);
        when(itemMapper.selectById(2L)).thenReturn(Item.builder().id(2L).projectId(1L).build());
        when(itemMapper.update(isNull(), any())).thenReturn(0);

        assertThatThrownBy(() -> service.deleteProjectItemForReview(1L, 2L, 1L))
                .isInstanceOf(AppException.class)
                .extracting(error -> ((AppException) error).getCode())
                .isEqualTo(ResultCode.OPERATION_FAIL.getCode());
        verify(itemTaskFlowMapper, never()).update(isNull(), any());
        verify(itemTaskNodeMapper, never()).update(isNull(), any());
        verify(taskInstanceMapper, never()).update(isNull(), any());
        verify(taskTemplateMapper, never()).update(isNull(), any());
    }

    @Test
    void deleteProjectItemForReview_cascadesSoftDeleteToFlowNodeAndInstance() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Item.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), ItemTaskFlow.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), ItemTaskNode.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskInstance.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskTemplate.class);
        when(itemMapper.selectById(2L)).thenReturn(
                Item.builder().id(2L).projectId(1L).taskTemplateId(9L).build());
        when(itemMapper.update(isNull(), any())).thenReturn(1);
        when(itemTaskFlowMapper.update(isNull(), any())).thenReturn(1);
        when(itemTaskNodeMapper.update(isNull(), any())).thenReturn(2);
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(2);
        when(taskTemplateMapper.update(isNull(), any())).thenReturn(1);

        service.deleteProjectItemForReview(1L, 2L, 1L);

        verify(itemMapper).update(isNull(), any());
        verify(itemTaskFlowMapper).update(isNull(), any());
        verify(itemTaskNodeMapper).update(isNull(), any());
        verify(taskInstanceMapper).update(isNull(), any());
        verify(taskTemplateMapper).update(isNull(), any());
    }



    @Test
    void reorderProjectItems_updatesOnlyChangedPositions() {
        when(itemMapper.selectList(any())).thenReturn(List.of(
                orderedItem(1L, 1L), orderedItem(2L, 2L), orderedItem(3L, 3L),
                orderedItem(4L, 4L), orderedItem(5L, 5L)));

        service.reorderProjectItems(reorderParams(List.of(1L, 2L, 3L, 4L, 5L), List.of(1L, 5L, 2L, 3L, 4L)));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ItemSortUpdateBO>> updates = ArgumentCaptor.forClass(List.class);
        verify(itemMapper).updateSorts(org.mockito.ArgumentMatchers.eq(1L), updates.capture());
        assertThat(updates.getValue()).extracting(ItemSortUpdateBO::getId).containsExactly(5L, 2L, 3L, 4L);
        assertThat(updates.getValue()).extracting(ItemSortUpdateBO::getSort).containsExactly(2L, 3L, 4L, 5L);
    }

    @Test
    void reorderProjectItems_rejectsStaleOrderWithoutWriting() {
        when(itemMapper.selectList(any())).thenReturn(List.of(
                orderedItem(1L, 2L), orderedItem(2L, 1L), orderedItem(3L, 3L)));

        assertThatThrownBy(() -> service.reorderProjectItems(
                reorderParams(List.of(1L, 2L, 3L), List.of(1L, 3L, 2L))))
                .isInstanceOf(AppException.class)
                .extracting(error -> ((AppException) error).getCode())
                .isEqualTo(ResultCode.OPERATION_FAIL.getCode());
        verify(itemMapper, never()).updateSorts(any(), any());
    }

    @Test
    void reorderProjectItems_rejectsMembershipChangesWithoutWriting() {
        when(itemMapper.selectList(any())).thenReturn(List.of(orderedItem(1L, 1L)));
        assertThatThrownBy(() -> service.reorderProjectItems(reorderParams(List.of(1L, 2L), List.of(2L, 1L))))
                .isInstanceOf(AppException.class)
                .extracting(error -> ((AppException) error).getCode())
                .isEqualTo(ResultCode.OPERATION_FAIL.getCode());
        verify(itemMapper, never()).updateSorts(any(), any());
    }

    @Test
    void reorderProjectItems_acceptsAlreadySavedOrderWithoutRewriting() {
        when(itemMapper.selectList(any())).thenReturn(List.of(orderedItem(1L, 2L), orderedItem(2L, 1L)));
        service.reorderProjectItems(reorderParams(List.of(1L, 2L), List.of(2L, 1L)));
        verify(itemMapper, never()).updateSorts(any(), any());
    }

    @Test
    void reorderProjectItems_rejectsDuplicateIds() {
        assertThatThrownBy(() -> service.reorderProjectItems(reorderParams(List.of(1L, 2L), List.of(1L, 1L))))
                .isInstanceOf(AppException.class)
                .extracting(error -> ((AppException) error).getCode())
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());
        verifyNoInteractions(itemMapper);
    }

    @Test
    void deleteProjectItem_withoutSubmissionRecord_reusesSoftDeleteCascade() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), ItemTaskFlow.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), ItemTaskNode.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskInstance.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskTemplate.class);
        when(itemMapper.selectById(2L)).thenReturn(Item.builder().id(2L).projectId(1L).taskTemplateId(9L).build());
        when(taskSubmissionMapper.selectItemIdsWithSubmissionHistory(List.of(2L))).thenReturn(List.of());
        when(itemMapper.update(isNull(), any())).thenReturn(1);

        service.deleteProjectItem(deleteParams(1L));

        verify(itemMapper).update(isNull(), any());
        verify(itemTaskFlowMapper).update(isNull(), any());
        verify(itemTaskNodeMapper).update(isNull(), any());
        verify(taskInstanceMapper).update(isNull(), any());
        verify(taskTemplateMapper).update(isNull(), any());
    }

    @Test
    void deleteProjectItem_withSubmissionRecord_rejectsWithoutDeleting() {
        when(itemMapper.selectById(2L)).thenReturn(Item.builder().id(2L).projectId(1L).build());
        when(taskSubmissionMapper.selectItemIdsWithSubmissionHistory(List.of(2L))).thenReturn(List.of(2L));

        assertThatThrownBy(() -> service.deleteProjectItem(deleteParams(1L)))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode());
                    assertThat(ex.getMsg()).isEqualTo("参数错误，项目存在提交记录，请提交删除申请");
                });
        verify(itemMapper, never()).update(isNull(), any());
    }

    @Test
    void deleteProjectItem_orgAdmin_passesCreatorCheck() {
        when(projectService.lockEnabledProject(any())).thenReturn(new ProjectAccessResultBO(9L));
        when(projectService.isPlanningManager(9L, 1L, 1L)).thenReturn(true);
        when(itemMapper.selectById(2L)).thenReturn(null);

        assertThatThrownBy(() -> service.deleteProjectItem(deleteParams(1L)))
                .isInstanceOf(AppException.class);
        verify(projectService).isPlanningManager(9L, 1L, 1L);
    }

    @Test
    void deleteProjectItem_nonCreator_rejects() {
        when(projectService.lockEnabledProject(any())).thenReturn(new ProjectAccessResultBO(9L));

        assertThatThrownBy(() -> service.deleteProjectItem(deleteParams(1L)))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
        verify(itemMapper, never()).selectById(any());
        verify(itemMapper, never()).update(isNull(), any());
    }

    @Test
    void completeProjectItem_marksInProgressItemCompleted() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskInstance.class);
        when(itemMapper.selectById(2L)).thenReturn(Item.builder()
                .id(2L).projectId(1L).status(ItemStatus.IN_PROGRESS).build());
        when(taskInstanceMapper.selectList(any())).thenReturn(List.of(
                TaskInstance.builder().id(8L).status(TaskInstanceStatus.COMPLETED).build()));
        when(itemMapper.update(isNull(), any())).thenReturn(1);

        service.completeProjectItem(completeParams(1L));

        verify(itemMapper).update(isNull(), any());
    }

    @Test
    void completeProjectItem_rejectsWhenAnyTaskIsUnfinished() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskInstance.class);
        when(itemMapper.selectById(2L)).thenReturn(Item.builder()
                .id(2L).projectId(1L).status(ItemStatus.IN_PROGRESS).build());
        when(taskInstanceMapper.selectList(any())).thenReturn(List.of(
                TaskInstance.builder().id(8L).status(TaskInstanceStatus.COMPLETED).build(),
                TaskInstance.builder().id(9L).status(TaskInstanceStatus.CLAIMED).build()));

        assertThatThrownBy(() -> service.completeProjectItem(completeParams(1L)))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ResultCode.OPERATION_FAIL.getCode());
                    assertThat(ex.getMsg()).isEqualTo("操作失败，项目中所有任务完成后才能标记完成");
                });
        verify(itemMapper, never()).update(isNull(), any());
    }

    @Test
    void completeProjectItem_rejectsWhenItemHasNoTasks() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskInstance.class);
        when(itemMapper.selectById(2L)).thenReturn(Item.builder()
                .id(2L).projectId(1L).status(ItemStatus.IN_PROGRESS).build());
        when(taskInstanceMapper.selectList(any())).thenReturn(List.of());

        assertThatThrownBy(() -> service.completeProjectItem(completeParams(1L)))
                .isInstanceOf(AppException.class);
        verify(itemMapper, never()).update(isNull(), any());
    }

    @Test
    void completeProjectItem_alreadyCompleted_doesNotWrite() {
        when(itemMapper.selectById(2L)).thenReturn(Item.builder()
                .id(2L).projectId(1L).status(ItemStatus.COMPLETED).build());

        service.completeProjectItem(completeParams(1L));

        verify(itemMapper, never()).update(isNull(), any());
    }

    @Test
    void completeProjectItem_nonCreator_rejects() {
        when(projectService.lockEnabledProject(any())).thenReturn(new ProjectAccessResultBO(9L));

        assertThatThrownBy(() -> service.completeProjectItem(completeParams(1L)))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
        verify(itemMapper, never()).selectById(any());
    }

    @Test
    void completeProjectItem_missingItem_rejects() {
        when(itemMapper.selectById(2L)).thenReturn(null);

        assertThatThrownBy(() -> service.completeProjectItem(completeParams(1L)))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.DATA_NOT_EXIT.getCode()));
        verify(itemMapper, never()).update(isNull(), any());
    }

    @Test
    void updateProjectItem_updatesTitleAndPublishesRenameEvent() {
        when(itemMapper.selectById(2L)).thenReturn(Item.builder()
                .id(2L).projectId(1L).title("第1话").build());
        when(itemMapper.updateTitleById(any(), any(), any(), any())).thenReturn(1);

        service.updateProjectItem(online.longlian.app.pojo.bo.workflow.item.ItemUpdateParamsBO.builder()
                .projectId(1L).itemId(2L).orgId(1L).userId(1L).title("  第1话（修）  ").build());

        verify(itemMapper).updateTitleById(org.mockito.ArgumentMatchers.eq(2L),
                org.mockito.ArgumentMatchers.eq(1L),
                org.mockito.ArgumentMatchers.eq("第1话（修）"), any());
        verify(eventPublisher).publishEvent(any(online.longlian.app.pojo.bo.common.DeletionTargetRenamedEvent.class));
    }

    @Test
    void updateProjectItem_blocksAdminOverrideWhenDisabledAndRejectsConcurrentMissingRow() {
        when(projectService.lockEnabledProject(any())).thenReturn(new ProjectAccessResultBO(1L, 5L));

        assertThatThrownBy(() -> service.updateProjectItem(online.longlian.app.pojo.bo.workflow.item.ItemUpdateParamsBO.builder()
                .projectId(1L).itemId(2L).orgId(1L).userId(9L).allowAdminOverride(false).title("新名").build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        when(itemMapper.selectById(2L)).thenReturn(Item.builder().id(2L).projectId(1L).title("原名").build());
        when(itemMapper.updateTitleById(any(), any(), any(), any())).thenReturn(0);
        assertThatThrownBy(() -> service.updateProjectItem(online.longlian.app.pojo.bo.workflow.item.ItemUpdateParamsBO.builder()
                .projectId(1L).itemId(2L).orgId(1L).userId(5L).allowAdminOverride(false).title("原名").build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.DATA_NOT_EXIT.getCode()));
    }

    @Test
    void createProjectItem_rejectsPersonalTemplateWhenAllowPersonalTemplateFalse() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskTemplate.class);
        when(taskTemplateMapper.selectById(1L)).thenReturn(
                TaskTemplate.builder().id(1L).orgId(1L).creatorId(1L)
                        .name("个人模板").status(Status.ENABLED).scope(TaskTemplateScope.PERSONAL).build());

        assertThatThrownBy(() -> service.createProjectItem(ItemCreateParamsBO.builder()
                .projectId(1L).orgId(1L).creatorId(1L).taskTemplateId(1L).title("第1话")
                .allowPersonalTemplate(false)
                .nodes(List.of(node(22L, 1, 1, null, null)))
                .build()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode()));
    }

    private ItemCompleteParamsBO completeParams(Long userId) {
        return ItemCompleteParamsBO.builder().projectId(1L).itemId(2L).orgId(1L).userId(userId).build();
    }

    private ItemDeleteParamsBO deleteParams(Long userId) {
        return ItemDeleteParamsBO.builder().projectId(1L).itemId(2L).orgId(1L).userId(userId).build();
    }

    private Item orderedItem(Long id, Long sort) {
        return Item.builder().id(id).projectId(1L).sort(sort).build();
    }

    private ItemReorderParamsBO reorderParams(List<Long> expected, List<Long> requested) {
        return ItemReorderParamsBO.builder().projectId(1L).orgId(1L).operatorId(1L)
                .expectedItemIds(expected).itemIds(requested).build();
    }

    private Project disabledProject() {
        return Project.builder().id(1L).orgId(1L).creatorId(1L).resourceStatus(Status.DISABLED).build();
    }
}
