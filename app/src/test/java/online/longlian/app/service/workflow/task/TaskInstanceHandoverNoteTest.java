package online.longlian.app.service.workflow.task;

import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.common.ResourceReadUrlGetResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskHandoverNoteResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceOperateParamsBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.entity.TaskSubmission;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.service.workflow.task.form.TaskFormService;
import online.longlian.common.enumeration.Status;
import online.longlian.common.enumeration.TaskSubmissionStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskInstanceHandoverNoteTest {

    @Mock
    private TaskInstanceMapper taskInstanceMapper;
    @Mock
    private TaskSubmissionMapper taskSubmissionMapper;
    @Mock
    private ItemMapper itemMapper;
    @Mock
    private ProjectMapper projectMapper;
    @Mock
    private ItemTaskNodeMapper itemTaskNodeMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private ResourceService resourceService;
    @Mock
    private TaskFormService taskFormService;
    @Mock
    private TaskAttachmentPresenter taskAttachmentPresenter;
    @Mock
    private OrganizationMembershipService organizationMembershipService;

    private TaskInstanceQueryHandler queryHandler;

    @BeforeEach
    void setUp() {
        TaskInstanceAssembler assembler = new TaskInstanceAssembler(
                userMapper, resourceService, taskFormService, taskAttachmentPresenter, organizationMembershipService);
        queryHandler = new TaskInstanceQueryHandler(
                taskInstanceMapper, taskSubmissionMapper, itemMapper, projectMapper, itemTaskNodeMapper, assembler);
    }

    private void stubVisibleInstance(TaskInstance instance) {
        when(taskInstanceMapper.selectById(instance.getId())).thenReturn(instance);
        when(itemMapper.selectById(instance.getItemId())).thenReturn(
                Item.builder().id(instance.getItemId()).projectId(instance.getProjectId()).build());
        when(projectMapper.selectById(instance.getProjectId())).thenReturn(
                Project.builder().id(instance.getProjectId()).orgId(10L).resourceStatus(Status.ENABLED).build());
    }

    @Test
    void firstStageReturnsEmptyList() {
        TaskInstance current = TaskInstance.builder().id(101L).projectId(2L).itemId(3L).itemTaskNodeId(11L).build();
        stubVisibleInstance(current);
        when(itemTaskNodeMapper.selectByItemIdOrdered(3L)).thenReturn(List.of(
                ItemTaskNode.builder().id(11L).itemId(3L).name("翻译").sort(1).parallelSort(1).build(),
                ItemTaskNode.builder().id(12L).itemId(3L).name("校对").sort(2).parallelSort(1).build()));

        List<TaskHandoverNoteResultBO> notes = queryHandler.listPreviousStageHandoverNotes(
                TaskInstanceOperateParamsBO.builder().instanceId(101L).orgId(10L).userId(1L).build());

        assertThat(notes).isEmpty();
    }

    @Test
    void returnsOnlyImmediatelyPrecedingParallelStageNonBlankNotesInOrder() {
        TaskInstance review = TaskInstance.builder().id(301L).projectId(2L).itemId(3L).itemTaskNodeId(31L).build();
        stubVisibleInstance(review);

        ItemTaskNode stage1Translate = ItemTaskNode.builder().id(11L).itemId(3L).name("翻译").sort(1).parallelSort(1).build();
        ItemTaskNode stage2Redraw = ItemTaskNode.builder().id(21L).itemId(3L).name("修图").sort(2).parallelSort(1).build();
        ItemTaskNode stage2Typeset = ItemTaskNode.builder().id(22L).itemId(3L).name("嵌字").sort(2).parallelSort(2).build();
        ItemTaskNode stage2Silent = ItemTaskNode.builder().id(23L).itemId(3L).name("特效").sort(2).parallelSort(3).build();
        ItemTaskNode stage2NoInst = ItemTaskNode.builder().id(24L).itemId(3L).name("无实例").sort(2).parallelSort(4).build();
        ItemTaskNode stage3Review = ItemTaskNode.builder().id(31L).itemId(3L).name("终审").sort(3).parallelSort(1).build();

        when(itemTaskNodeMapper.selectByItemIdOrdered(3L)).thenReturn(
                List.of(stage1Translate, stage2Redraw, stage2Typeset, stage2Silent, stage2NoInst, stage3Review));

        TaskInstance redrawInst = TaskInstance.builder().id(201L).itemId(3L).itemTaskNodeId(21L).build();
        TaskInstance typesetInst = TaskInstance.builder().id(202L).itemId(3L).itemTaskNodeId(22L).build();
        TaskInstance silentInst = TaskInstance.builder().id(203L).itemId(3L).itemTaskNodeId(23L).build();
        when(taskInstanceMapper.selectByItemAndNodeIds(3L, List.of(21L, 22L, 23L, 24L)))
                .thenReturn(List.of(typesetInst, redrawInst, silentInst));

        LocalDateTime t1 = LocalDateTime.of(2026, 12, 6, 14, 0);
        LocalDateTime t2 = LocalDateTime.of(2026, 12, 6, 15, 0);
        when(taskSubmissionMapper.selectSubmittedByInstanceIds(List.of(202L, 201L, 203L))).thenReturn(List.of(
                TaskSubmission.builder().id(902L).taskInstanceId(202L).submitterId(2L)
                        .versionNo(2).status(TaskSubmissionStatus.SUBMITTED).createdAt(t2)
                        .handoverNote("P11 注释已竖排").build(),
                TaskSubmission.builder().id(901L).taskInstanceId(201L).submitterId(1L)
                        .versionNo(1).status(TaskSubmissionStatus.SUBMITTED).createdAt(t1)
                        .handoverNote("P7 跨页已补齐").build(),
                TaskSubmission.builder().id(903L).taskInstanceId(203L).submitterId(3L)
                        .versionNo(1).status(TaskSubmissionStatus.SUBMITTED).createdAt(t1)
                        .handoverNote("   ").build()));

        when(userMapper.selectBatchIds(anyCollection())).thenReturn(List.of(
                User.builder().id(1L).nickname("白露").avatarFileId(501L).build(),
                User.builder().id(2L).nickname("木子").build()));
        when(resourceService.getResourceReadUrls(List.of(501L)))
                .thenReturn(Map.of(501L, new ResourceReadUrlGetResultBO("https://cdn.example/avatar.png", null, null)));

        List<TaskHandoverNoteResultBO> notes = queryHandler.listPreviousStageHandoverNotes(
                TaskInstanceOperateParamsBO.builder().instanceId(301L).orgId(10L).userId(9L).build());

        assertThat(notes).hasSize(2);
        assertThat(notes.get(0).taskInstanceId()).isEqualTo("201");
        assertThat(notes.get(0).taskName()).isEqualTo("修图");
        assertThat(notes.get(0).submitter().nickname()).isEqualTo("白露");
        assertThat(notes.get(0).submitter().avatarUrl()).contains("https://cdn.example/avatar.png");
        assertThat(notes.get(0).handoverNote()).isEqualTo("P7 跨页已补齐");

        assertThat(notes.get(1).taskInstanceId()).isEqualTo("202");
        assertThat(notes.get(1).taskName()).isEqualTo("嵌字");
        assertThat(notes.get(1).submitter().nickname()).isEqualTo("木子");
        assertThat(notes.get(1).handoverNote()).isEqualTo("P11 注释已竖排");
    }

    @Test
    void returnsEmptyWhenPreviousStageHasNoInstancesOrOnlyBlankNotes() {
        TaskInstance current = TaskInstance.builder().id(201L).projectId(2L).itemId(3L).itemTaskNodeId(12L).build();
        stubVisibleInstance(current);
        when(itemTaskNodeMapper.selectByItemIdOrdered(3L)).thenReturn(List.of(
                ItemTaskNode.builder().id(11L).itemId(3L).name("翻译").sort(1).parallelSort(1).build(),
                ItemTaskNode.builder().id(12L).itemId(3L).name("校对").sort(2).parallelSort(1).build()));
        when(taskInstanceMapper.selectByItemAndNodeIds(3L, List.of(11L))).thenReturn(List.of());

        assertThat(queryHandler.listPreviousStageHandoverNotes(
                TaskInstanceOperateParamsBO.builder().instanceId(201L).orgId(10L).userId(1L).build())).isEmpty();

        TaskInstance prevInst = TaskInstance.builder().id(101L).itemId(3L).itemTaskNodeId(11L).build();
        when(taskInstanceMapper.selectByItemAndNodeIds(3L, List.of(11L))).thenReturn(List.of(prevInst));
        when(taskSubmissionMapper.selectSubmittedByInstanceIds(List.of(101L))).thenReturn(List.of(
                TaskSubmission.builder().id(801L).taskInstanceId(101L).submitterId(1L)
                        .versionNo(1).status(TaskSubmissionStatus.SUBMITTED).handoverNote("   ").build()));

        assertThat(queryHandler.listPreviousStageHandoverNotes(
                TaskInstanceOperateParamsBO.builder().instanceId(201L).orgId(10L).userId(1L).build())).isEmpty();
    }
}
