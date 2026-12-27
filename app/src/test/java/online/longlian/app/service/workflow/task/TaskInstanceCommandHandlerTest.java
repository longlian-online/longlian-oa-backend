package online.longlian.app.service.workflow.task;


import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.pojo.bo.workflow.task.ItemStageNodeStatusBO;
import online.longlian.app.pojo.entity.TaskSubmission;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.bo.common.ResourceBindBatchParamsBO;
import online.longlian.app.service.organization.MemberSubmissionStatisticsService;
import online.longlian.app.service.workflow.task.form.TaskFormService;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.common.enumeration.TaskInstanceStatus;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import java.util.Map;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TaskInstanceCommandHandlerTest {

    @Mock
    private TaskInstanceMapper taskInstanceMapper;
    @Mock
    private TaskSubmissionMapper taskSubmissionMapper;
    @Mock
    private ItemTaskNodeMapper itemTaskNodeMapper;
    @Mock
    private MemberSubmissionStatisticsService memberSubmissionStatisticsService;
    @Mock
    private ResourceService resourceService;

    private final Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneId.of("UTC"));
    private TaskInstanceCommandHandler handler;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskInstance.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskSubmission.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), ItemTaskNode.class);
        handler = new TaskInstanceCommandHandler(taskInstanceMapper, taskSubmissionMapper,
                itemTaskNodeMapper, memberSubmissionStatisticsService, clock, new TaskFormService(), resourceService,
                online.longlian.app.common.config.JacksonConfig.createObjectMapper());
        lenient().when(taskInstanceMapper.selectItemStageNodeStatuses(anyList())).thenReturn(List.of());
    }

    @Test
    void claim_pendingInstance_succeeds() {
        TaskInstance instance = TaskInstance.builder().revision(0L).id(1L).status(TaskInstanceStatus.PENDING).build();
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);

        handler.claim(instance, 10L);

        assertRevisionIncrement(TaskInstanceStatus.PENDING);
    }

    @Test
    void claim_nonPendingInstance_throws() {
        TaskInstance instance = TaskInstance.builder().revision(0L).id(1L).status(TaskInstanceStatus.CLAIMED).build();

        assertThatThrownBy(() -> handler.claim(instance, 10L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("该任务不可接取");
    }

    @Test
    void claim_concurrentUpdate_throws() {
        TaskInstance instance = TaskInstance.builder().revision(0L).id(1L).status(TaskInstanceStatus.PENDING).build();
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(0);

        assertThatThrownBy(() -> handler.claim(instance, 10L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("该任务状态已变更");
    }

    @Test
    void assign_pendingInstance_claimsForAssignee() {
        TaskInstance instance = TaskInstance.builder().revision(0L).id(1L).status(TaskInstanceStatus.PENDING).build();
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);

        handler.assign(instance, 20L, "0");

        assertRevisionIncrement(TaskInstanceStatus.PENDING);
        assertThat(capturedSqlSet()).contains("assignee_id", "claimed_at", "status");
    }

    @Test
    void assign_claimedInstance_throws() {
        TaskInstance instance = TaskInstance.builder().revision(1L).id(1L)
                .status(TaskInstanceStatus.CLAIMED).assigneeId(20L).build();

        assertThatThrownBy(() -> handler.assign(instance, 30L, "1"))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("该任务不可分配");
        verify(taskInstanceMapper, never()).update(any(), any());
    }

    @Test
    void assign_staleRevision_throws() {
        TaskInstance instance = TaskInstance.builder().revision(2L).id(1L).status(TaskInstanceStatus.PENDING).build();

        assertThatThrownBy(() -> handler.assign(instance, 20L, "1"))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("该任务状态已变更");
        verify(taskInstanceMapper, never()).update(any(), any());
    }


    @Test
    void abandon_claimedBySameUser_succeeds() {
        TaskInstance instance = TaskInstance.builder().revision(0L).id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L).build();
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(itemTaskNodeMapper.selectById(any())).thenReturn(ItemTaskNode.builder().sort(1).build());

        handler.abandon(instance, 10L, false, "0");

        assertRevisionIncrement(TaskInstanceStatus.CLAIMED);
    }

    @Test
    void abandon_notClaimed_throws() {
        TaskInstance instance = TaskInstance.builder().revision(0L).id(1L).status(TaskInstanceStatus.PENDING).build();

        assertThatThrownBy(() -> handler.abandon(instance, 10L, false, "0"))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("该任务不可放弃");
    }

    @Test
    void abandon_wrongUser_throws() {
        TaskInstance instance = TaskInstance.builder().revision(0L).id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(99L).build();

        assertThatThrownBy(() -> handler.abandon(instance, 10L, false, "0"))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("仅接取人、企划负责人或具备企划代管权限的成员可放弃任务");
    }

    @Test
    void submit_firstSubmission_assignsVersionOne() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .build();
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.insert(any(TaskSubmission.class))).thenAnswer(invocation -> {
            invocation.<TaskSubmission>getArgument(0).setId(901L);
            return 1;
        });
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(ItemTaskNode.builder().id(4L).sort(1).metaSchema("[]").build());

        var result = handler.submit(instance, 10L, 5L, Map.of(), null);
        assertThat(result.getSubmissionId()).isEqualTo(901L);
        assertThat(result.getTriggeredAt()).isEqualTo(java.time.LocalDateTime.now(clock));
        assertThat(result.getBeforeNodes()).isEmpty();

        verify(taskSubmissionMapper).insert(org.mockito.ArgumentMatchers.<TaskSubmission>argThat(
                submission -> submission.getVersionNo() != null && submission.getVersionNo() == 1));
    }

    @Test
    void submit_followingSubmission_assignsMaxVersionPlusOne() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .build();
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.selectOne(any())).thenReturn(
                TaskSubmission.builder().id(9L).versionNo(3).build());
        when(taskSubmissionMapper.insert(any(TaskSubmission.class))).thenReturn(1);
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(ItemTaskNode.builder().id(4L).sort(1).metaSchema("[]").build());

        handler.submit(instance, 10L, 5L, Map.of(), null);

        verify(taskSubmissionMapper).insert(org.mockito.ArgumentMatchers.<TaskSubmission>argThat(
                submission -> submission.getVersionNo() != null && submission.getVersionNo() == 4));
    }

    @Test
    void submit_legacyRowWithoutVersion_stillAssignsVersionOne() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .build();
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.selectOne(any())).thenReturn(TaskSubmission.builder().id(9L).build());
        when(taskSubmissionMapper.insert(any(TaskSubmission.class))).thenReturn(1);
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(ItemTaskNode.builder().id(4L).sort(1).metaSchema("[]").build());

        handler.submit(instance, 10L, 5L, Map.of(), null);

        verify(taskSubmissionMapper).insert(org.mockito.ArgumentMatchers.<TaskSubmission>argThat(
                submission -> submission.getVersionNo() != null && submission.getVersionNo() == 1));
    }

    @Test
    void submit_claimedBySameUser_succeeds() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .build();
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.insert(any(TaskSubmission.class))).thenReturn(1);
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(ItemTaskNode.builder().id(4L).sort(1).metaSchema("[]").build());

        handler.submit(instance, 10L, 5L, Map.of(), null);

        verify(taskSubmissionMapper).insert(any(TaskSubmission.class));
        verify(memberSubmissionStatisticsService).incrementSubmitCount(10L, 2L);
        assertRevisionIncrement(TaskInstanceStatus.CLAIMED);
    }

    @Test
    void submit_notClaimed_throws() {
        TaskInstance instance = TaskInstance.builder().revision(0L).id(1L).status(TaskInstanceStatus.PENDING).build();

        assertThatThrownBy(() -> handler.submit(instance, 10L, 5L, Map.of(), null))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("该任务不可提交");
    }

    @Test
    void shouldRejectSubmitWhenPreviousParallelSlotIsIncomplete() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .build();
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(
                ItemTaskNode.builder().id(4L).sort(2).metaSchema("[]").build());
        when(taskInstanceMapper.selectItemStageNodeStatuses(List.of(3L))).thenReturn(List.of(
                new ItemStageNodeStatusBO(3L, 1L, "翻译", 1, 1, true),
                new ItemStageNodeStatusBO(3L, 2L, "校对", 1, 2, false),
                new ItemStageNodeStatusBO(3L, 4L, "嵌字", 2, 1, false)));

        assertThatThrownBy(() -> handler.submit(instance, 10L, 5L, Map.of(), null))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("请先完成前置阶段");
        verifyNoInteractions(resourceService, taskSubmissionMapper, memberSubmissionStatisticsService);
        verify(taskInstanceMapper, never()).update(isNull(), any());
    }

    @Test
    void shouldSubmitWhenPreviousStagesCompletedAndSameStageSlotStillPending() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .build();
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(
                ItemTaskNode.builder().id(4L).sort(2).metaSchema("[]").build());
        when(taskInstanceMapper.selectItemStageNodeStatuses(List.of(3L))).thenReturn(List.of(
                new ItemStageNodeStatusBO(3L, 1L, "翻译", 1, 1, true),
                new ItemStageNodeStatusBO(3L, 2L, "校对", 1, 2, true),
                new ItemStageNodeStatusBO(3L, 4L, "嵌字", 2, 1, false),
                new ItemStageNodeStatusBO(3L, 5L, "校对嵌字", 2, 2, false)));
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.insert(any(TaskSubmission.class))).thenReturn(1);

        handler.submit(instance, 10L, 5L, Map.of(), null);

        verify(taskSubmissionMapper).insert(any(TaskSubmission.class));
        verify(memberSubmissionStatisticsService).incrementSubmitCount(10L, 2L);
    }

    @Test
    void shouldRejectWrongSubmitterBeforeParsingOrBinding() {
        TaskInstance instance = TaskInstance.builder().revision(0L).id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(20L).build();
        assertThatThrownBy(() -> handler.submit(instance, 10L, 5L, Map.of(), null)).isInstanceOf(AppException.class);
        verifyNoInteractions(itemTaskNodeMapper, resourceService, taskSubmissionMapper, memberSubmissionStatisticsService);
        verify(taskInstanceMapper, never()).update(isNull(), any());
    }

    @Test
    void shouldRejectUnknownFieldsBeforeBindingOrStateUpdate() {
        TaskInstance instance = TaskInstance.builder().revision(0L).id(1L).itemId(3L).itemTaskNodeId(4L)
                .status(TaskInstanceStatus.CLAIMED).assigneeId(10L).build();
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(ItemTaskNode.builder().sort(1).metaSchema("[]").build());
        assertThatThrownBy(() -> handler.submit(instance, 10L, 5L, Map.of("unknown", "value"), null))
                .isInstanceOf(AppException.class);
        verifyNoInteractions(resourceService, taskSubmissionMapper, memberSubmissionStatisticsService);
        verify(taskInstanceMapper, never()).update(isNull(), any());
    }

    @Test
    void shouldBindValidatedFilesBeforePersistingSubmission() {
        TaskInstance instance = TaskInstance.builder().revision(0L).id(1L).itemId(3L).itemTaskNodeId(4L).projectId(2L)
                .status(TaskInstanceStatus.CLAIMED).assigneeId(10L).build();
        String schema = "[{\"key\":\"file\",\"label\":\"附件\",\"type\":\"file\",\"required\":true,\"options\":[]}]";
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(ItemTaskNode.builder().sort(1).metaSchema(schema).build());
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.insert(any(TaskSubmission.class))).thenReturn(1);

        handler.submit(instance, 10L, 5L, Map.of("file", Map.of("fileId", "9")), null);

        org.mockito.InOrder order = inOrder(resourceService, taskInstanceMapper, taskSubmissionMapper, memberSubmissionStatisticsService);
        order.verify(resourceService).bindBizResources(org.mockito.ArgumentMatchers.<ResourceBindBatchParamsBO>argThat(bind ->
                List.of(9L).equals(bind.getResourceIds())
                        && "task_submit".equals(bind.getBizType())
                        && bind.getBizId().equals(1L)
                        && bind.getOrgId().equals(5L)
                        && bind.getCreatorId().equals(10L)));
        order.verify(taskInstanceMapper).update(isNull(), any());
        order.verify(taskSubmissionMapper).insert(org.mockito.ArgumentMatchers.<TaskSubmission>argThat(
                submission -> submission.getMetadata().equals("{\"file\":{\"fileId\":\"9\"}}")));
        order.verify(memberSubmissionStatisticsService).incrementSubmitCount(10L, 2L);
    }

    @Test
    void shouldNotPersistTaskWhenAttachmentBindingFails() {
        TaskInstance instance = TaskInstance.builder().revision(0L).id(1L).itemId(3L).itemTaskNodeId(4L)
                .status(TaskInstanceStatus.CLAIMED).assigneeId(10L).build();
        String schema = "[{\"key\":\"file\",\"label\":\"附件\",\"type\":\"file\",\"required\":true,\"options\":[]}]";
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(ItemTaskNode.builder().sort(1).metaSchema(schema).build());
        doThrow(new AppException(online.longlian.app.common.result.ResultCode.UNAUTHORIZED_OPERATION))
                .when(resourceService).bindBizResources(any());

        assertThatThrownBy(() -> handler.submit(instance, 10L, 5L, Map.of("file", Map.of("fileId", "9")), null))
                .isInstanceOf(AppException.class);
        verifyNoInteractions(taskSubmissionMapper, memberSubmissionStatisticsService);
        verify(taskInstanceMapper, never()).update(isNull(), any());
    }

    @Test
    void reset_completedBySameUser_succeeds() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.COMPLETED).assigneeId(10L)
                .projectId(2L)
                .build();
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.update(isNull(), any())).thenReturn(1);

        handler.reset(instance, 10L);

        verify(taskSubmissionMapper).update(isNull(), any());
        verify(memberSubmissionStatisticsService).revertSubmitCount(10L, 2L);
        assertRevisionIncrement(TaskInstanceStatus.COMPLETED);
    }

    @Test
    void reset_notCompleted_throws() {
        TaskInstance instance = TaskInstance.builder().revision(0L).id(1L).status(TaskInstanceStatus.CLAIMED).build();

        assertThatThrownBy(() -> handler.reset(instance, 10L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("该任务不可重置");
    }

    @Test
    void reject_assigneeWithoutNextStage_throws() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.COMPLETED).assigneeId(10L)
                .build();

        assertThatThrownBy(() -> handler.reject(instance, 10L, false, "0", "bad"))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("仅企划负责人、具备企划代管权限的成员或下一阶段执行人可打回该任务");
    }

    @Test
    void reject_notCompleted_throws() {
        TaskInstance instance = TaskInstance.builder().revision(0L).id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L).build();

        assertThatThrownBy(() -> handler.reject(instance, 20L, false, "0", "bad"))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("该任务不可打回");
    }

    @Test
    void reject_notNextStageExecutor_throws() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.COMPLETED).assigneeId(10L)
                .itemTaskNodeId(4L).taskFlowId(5L)
                .build();
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(null);

        assertThatThrownBy(() -> handler.reject(instance, 20L, false, "0", "bad"))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("仅企划负责人、具备企划代管权限的成员或下一阶段执行人可打回该任务");
    }

    @Test
    void reject_nextStageExecutor_succeeds() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.COMPLETED).assigneeId(10L)
                .itemTaskNodeId(4L).taskFlowId(5L).projectId(2L)
                .build();
        ItemTaskNode currentNode = ItemTaskNode.builder().id(4L).sort(1).build();
        ItemTaskNode nextNode = ItemTaskNode.builder().id(6L).sort(2).build();
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(currentNode);
        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of(nextNode));
        when(taskInstanceMapper.selectCount(any())).thenReturn(1L, 0L);
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.selectList(any())).thenReturn(List.of(TaskSubmission.builder()
                .id(1L).submitterId(10L).build()));

        handler.reject(instance, 20L, false, "0", "需要修改");

        verify(memberSubmissionStatisticsService).revertSubmitCount(10L, 2L);
        assertRevisionIncrement(TaskInstanceStatus.COMPLETED);
    }

    @Test
    void reject_assigneeWhoClaimedNextStage_succeeds() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.COMPLETED).assigneeId(10L)
                .itemTaskNodeId(4L).taskFlowId(5L).projectId(2L)
                .build();
        ItemTaskNode currentNode = ItemTaskNode.builder().id(4L).sort(1).build();
        ItemTaskNode nextNode = ItemTaskNode.builder().id(6L).sort(2).build();
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(currentNode);
        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of(nextNode));
        when(taskInstanceMapper.selectCount(any())).thenReturn(1L, 0L);
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.selectList(any())).thenReturn(List.of(TaskSubmission.builder()
                .id(1L).submitterId(10L).build()));

        handler.reject(instance, 10L, false, "0", "自己打回");

        verify(taskSubmissionMapper).update(isNull(), any());
        verify(memberSubmissionStatisticsService).revertSubmitCount(10L, 2L);
    }

    @Test
    void reject_noLaterNodes_throws() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.COMPLETED).assigneeId(10L)
                .itemTaskNodeId(4L).taskFlowId(5L)
                .build();
        ItemTaskNode currentNode = ItemTaskNode.builder().id(4L).sort(1).build();
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(currentNode);
        when(itemTaskNodeMapper.selectList(any())).thenReturn(Collections.emptyList());

        assertThatThrownBy(() -> handler.reject(instance, 20L, false, "0", "bad"))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("仅企划负责人、具备企划代管权限的成员或下一阶段执行人可打回该任务");
    }

    // ---- #223 claimed_at：接取写入、放弃清空、打回/重置不动 ----

    @SuppressWarnings("unchecked")
    private String capturedSqlSet() {
        ArgumentCaptor<Wrapper<TaskInstance>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(taskInstanceMapper).update(isNull(), captor.capture());
        return ((LambdaUpdateWrapper<TaskInstance>) captor.getValue()).getSqlSet();
    }

    @SuppressWarnings("unchecked")
    private void assertRevisionIncrement(TaskInstanceStatus previousStatus) {
        ArgumentCaptor<Wrapper<TaskInstance>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(taskInstanceMapper).update(isNull(), captor.capture());
        LambdaUpdateWrapper<TaskInstance> update = (LambdaUpdateWrapper<TaskInstance>) captor.getValue();
        String condition = update.getSqlSegment();
        assertThat(condition).contains("id =", "status =", "revision =");
        assertThat(update.getSqlSet().replaceAll("\\s+", "")).contains("revision=revision+1");
        java.util.regex.Matcher revision = java.util.regex.Pattern.compile(
                "revision\\s*=\\s*#\\{ew\\.paramNameValuePairs\\.(MPGENVAL\\d+)\\}")
                .matcher(condition);
        assertThat(revision.find()).isTrue();
        assertThat(update.getParamNameValuePairs().get(revision.group(1))).isEqualTo(0L);
        assertThat(update.getParamNameValuePairs()).containsValue(previousStatus);
    }

    @Test
    void claim_setsClaimedAt() {
        TaskInstance instance = TaskInstance.builder().revision(0L).id(1L).status(TaskInstanceStatus.PENDING).build();
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);

        handler.claim(instance, 10L);

        assertThat(capturedSqlSet()).contains("claimed_at=");
    }

    @Test
    void abandon_clearsClaimedAt() {
        TaskInstance instance = TaskInstance.builder().revision(0L).id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L).build();
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(itemTaskNodeMapper.selectById(any())).thenReturn(ItemTaskNode.builder().sort(1).build());

        handler.abandon(instance, 10L, false, "0");

        assertThat(capturedSqlSet()).contains("claimed_at=");
    }

    @Test
    void reject_keepsClaimedAt() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.COMPLETED).assigneeId(10L)
                .itemTaskNodeId(4L).taskFlowId(5L).projectId(2L)
                .build();
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(ItemTaskNode.builder().id(4L).sort(1).build());
        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of(ItemTaskNode.builder().id(6L).sort(2).build()));
        when(taskInstanceMapper.selectCount(any())).thenReturn(1L, 0L);
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.selectList(any())).thenReturn(List.of(TaskSubmission.builder()
                .id(1L).submitterId(10L).build()));

        handler.reject(instance, 20L, false, "0", "需要修改");

        assertThat(capturedSqlSet()).doesNotContain("claimed_at").doesNotContain("assignee_id");
    }

    @Test
    void reset_keepsClaimedAt() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.COMPLETED).assigneeId(10L).projectId(2L)
                .build();
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.update(isNull(), any())).thenReturn(1);

        handler.reset(instance, 10L);

        assertThat(capturedSqlSet()).doesNotContain("claimed_at");
    }

    @Test
    void proxySubmit_pendingTask_recordsAssigneeAndSpecifiedTime() {
        LocalDateTime submittedAt = LocalDateTime.of(2025, 10, 1, 9, 30, 0);
        TaskInstance instance = pendingProxyInstance();
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.insert(any(TaskSubmission.class))).thenAnswer(invocation -> {
            invocation.<TaskSubmission>getArgument(0).setId(901L);
            return 1;
        });
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(ItemTaskNode.builder().id(4L).sort(1).metaSchema("[]").build());

        var result = handler.proxySubmit(instance, 20L, 5L, 10L, Map.of(), null, submittedAt, "0");

        assertThat(result.getSubmissionId()).isEqualTo(901L);
        assertThat(result.getTriggeredAt()).isEqualTo(LocalDateTime.now(clock));
        verify(taskSubmissionMapper).insert(org.mockito.ArgumentMatchers.<TaskSubmission>argThat(submission ->
                submission.getSubmitterId().equals(20L)
                        && submission.getCreatedAt().equals(submittedAt)
                        && submission.getVersionNo() == 1));
        verify(memberSubmissionStatisticsService).incrementSubmitCount(20L, 2L, submittedAt);
        verify(resourceService).bindBizResources(org.mockito.ArgumentMatchers.<ResourceBindBatchParamsBO>argThat(bind ->
                bind.getCreatorId().equals(10L)));
        assertThat(capturedSqlSet()).contains("submitted_at", "claimed_at", "completed_at", "assignee_id");
        assertRevisionIncrement(TaskInstanceStatus.PENDING);
    }

    @Test
    void proxySubmit_claimedTask_throws() {
        TaskInstance instance = TaskInstance.builder().revision(0L).id(1L).status(TaskInstanceStatus.CLAIMED).build();

        assertThatThrownBy(() -> handler.proxySubmit(instance, 20L, 5L, 10L, Map.of(), null,
                LocalDateTime.of(2025, 10, 1, 9, 30), "0"))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("该任务已接取，不能代提交");
    }

    @Test
    void proxySubmit_completedTask_throws() {
        TaskInstance instance = TaskInstance.builder().revision(0L).id(1L).status(TaskInstanceStatus.COMPLETED).build();

        assertThatThrownBy(() -> handler.proxySubmit(instance, 20L, 5L, 10L, Map.of(), null,
                LocalDateTime.of(2025, 10, 1, 9, 30), "0"))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("该任务已提交，不能代提交");
    }

    @Test
    void readDraftValues_withoutDraft_returnsEmptyObject() {
        TaskInstance missing = TaskInstance.builder().build();
        TaskInstance blank = TaskInstance.builder().draftMetadata("  ").build();
        TaskInstance jsonNull = TaskInstance.builder().draftMetadata("null").build();
        TaskInstance unreadable = TaskInstance.builder().draftMetadata("not-json").build();
        TaskInstance array = TaskInstance.builder().draftMetadata("[]").build();
        TaskInstance saved = TaskInstance.builder().draftMetadata("{\"note\":\"a\"}").build();

        assertThat(handler.readDraftValues(missing)).isEmpty();
        assertThat(handler.readDraftValues(blank)).isEmpty();
        assertThat(handler.readDraftValues(jsonNull)).isEmpty();
        assertThat(handler.readDraftValues(unreadable)).isEmpty();
        assertThat(handler.readDraftValues(array)).isEmpty();
        assertThat(handler.readDraftValues(saved)).containsEntry("note", "a");
    }

    @Test
    void saveDraft_firstSave_bindsNewAttachmentAndUpdatesDraft() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .build();
        String schema = "[{\"key\":\"file\",\"label\":\"附件\",\"type\":\"file\",\"required\":false,\"options\":[]},"
                + "{\"key\":\"extra\",\"label\":\"说明\",\"type\":\"text\",\"required\":false,\"options\":[]}]";
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(ItemTaskNode.builder().id(4L).sort(1).metaSchema(schema).build());
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);

        Long id = handler.saveDraft(instance, 10L, 5L, Map.of("extra", "draft", "file", Map.of("fileId", "101")), null);

        assertThat(id).isEqualTo(1L);
        ArgumentCaptor<ResourceBindBatchParamsBO> captor = ArgumentCaptor.forClass(ResourceBindBatchParamsBO.class);
        verify(resourceService).bindBizResources(captor.capture());
        assertThat(captor.getValue().getResourceIds()).containsExactly(101L);
        assertThat(captor.getValue().getBizId()).isEqualTo(1L);
    }

    @Test
    void saveDraft_existingDraft_skipsAlreadyBoundOwnedFileIds() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .draftMetadata("{\"file\":{\"fileId\":\"101\"}}")
                .build();
        String schema = "[{\"key\":\"file\",\"label\":\"附件\",\"type\":\"file\",\"required\":false,\"options\":[]},"
                + "{\"key\":\"extra\",\"label\":\"说明\",\"type\":\"text\",\"required\":false,\"options\":[]}]";
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(ItemTaskNode.builder().id(4L).sort(1).metaSchema(schema).build());
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(resourceService.findActivatedIdsForCreator("task_submit", 1L, 5L, 10L, List.of(101L)))
                .thenReturn(java.util.Set.of(101L));

        handler.saveDraft(instance, 10L, 5L, Map.of("extra", "updated", "file", Map.of("fileId", "101")), null);

        ArgumentCaptor<ResourceBindBatchParamsBO> captor = ArgumentCaptor.forClass(ResourceBindBatchParamsBO.class);
        verify(resourceService).bindBizResources(captor.capture());
        assertThat(captor.getValue().getResourceIds()).isEmpty();
    }

    @Test
    void submit_reusingDraftAttachment_skipsAlreadyBoundAndBindsOnlyNewFiles() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .draftMetadata("{\"fileA\":{\"fileId\":\"101\"},\"note\":{\"fileId\":\"102\"}}")
                .build();
        String schema = "[{\"key\":\"fileA\",\"label\":\"旧附件\",\"type\":\"file\",\"required\":true,\"options\":[]},"
                + "{\"key\":\"fileB\",\"label\":\"新附件\",\"type\":\"file\",\"required\":true,\"options\":[]},"
                + "{\"key\":\"note\",\"label\":\"说明\",\"type\":\"text\",\"required\":false,\"options\":[]}]";
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(ItemTaskNode.builder().id(4L).sort(1).metaSchema(schema).build());
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.insert(any(TaskSubmission.class))).thenReturn(1);
        when(resourceService.findActivatedIdsForCreator("task_submit", 1L, 5L, 10L, List.of(101L)))
                .thenReturn(java.util.Set.of(101L));

        handler.submit(instance, 10L, 5L,
                Map.of("fileA", Map.of("fileId", "101"), "fileB", Map.of("fileId", "102")),
                null);

        ArgumentCaptor<ResourceBindBatchParamsBO> captor = ArgumentCaptor.forClass(ResourceBindBatchParamsBO.class);
        verify(resourceService).bindBizResources(captor.capture());
        assertThat(captor.getValue().getResourceIds()).containsExactly(102L);
    }

    @Test
    void submit_draftFileNotActivatedForCreator_stillPassesToBindBizResources() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .draftMetadata("{\"fileA\":{\"fileId\":\"101\"}}")
                .build();
        String schema = "[{\"key\":\"fileA\",\"label\":\"附件\",\"type\":\"file\",\"required\":true,\"options\":[]}]";
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(ItemTaskNode.builder().id(4L).sort(1).metaSchema(schema).build());
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.insert(any(TaskSubmission.class))).thenReturn(1);
        when(resourceService.findActivatedIdsForCreator("task_submit", 1L, 5L, 10L, List.of(101L)))
                .thenReturn(java.util.Set.of());

        handler.submit(instance, 10L, 5L, Map.of("fileA", Map.of("fileId", "101")), null);

        ArgumentCaptor<ResourceBindBatchParamsBO> captor = ArgumentCaptor.forClass(ResourceBindBatchParamsBO.class);
        verify(resourceService).bindBizResources(captor.capture());
        assertThat(captor.getValue().getResourceIds()).containsExactly(101L);
    }

    @Test
    void submit_withoutDraftOrWithInvalidDraftFileNode_doesNotSkipResourceBinding() {
        TaskInstance noDraft = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .draftMetadata(null)
                .build();
        String schema = "[{\"key\":\"fileA\",\"label\":\"附件\",\"type\":\"file\",\"required\":true,\"options\":[]}]";
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(ItemTaskNode.builder().id(4L).sort(1).metaSchema(schema).build());
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.insert(any(TaskSubmission.class))).thenReturn(1);

        handler.submit(noDraft, 10L, 5L, Map.of("fileA", Map.of("fileId", "101")), null);

        ArgumentCaptor<ResourceBindBatchParamsBO> captor = ArgumentCaptor.forClass(ResourceBindBatchParamsBO.class);
        verify(resourceService).bindBizResources(captor.capture());
        assertThat(captor.getValue().getResourceIds()).containsExactly(101L);
        verify(resourceService, never()).findActivatedIdsForCreator(any(), any(), any(), any(), any());

        TaskInstance nonObjectDraft = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .draftMetadata("[1,2]")
                .build();
        handler.saveDraft(nonObjectDraft, 10L, 5L, Map.of("fileA", Map.of("fileId", "102")), null);

        TaskInstance badFileIdDraft = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .draftMetadata("{\"fileA\":{\"fileId\":\"abc\"}}")
                .build();
        handler.saveDraft(badFileIdDraft, 10L, 5L, Map.of("fileA", Map.of("fileId", "103")), null);

        TaskInstance nonTextFileIdDraft = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .draftMetadata("{\"fileA\":{\"fileId\":104}}")
                .build();
        handler.saveDraft(nonTextFileIdDraft, 10L, 5L, Map.of("fileA", Map.of("fileId", "104")), null);

        TaskInstance scalarFieldDraft = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .draftMetadata("{\"fileA\":\"not-an-object\"}")
                .build();
        handler.saveDraft(scalarFieldDraft, 10L, 5L, Map.of("fileA", Map.of("fileId", "105")), null);
    }

    @Test
    void saveDraft_corruptedPreviousDraftJson_bindsNewFileSafely() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .draftMetadata("{broken")
                .build();
        String schema = "[{\"key\":\"file\",\"label\":\"附件\",\"type\":\"file\",\"required\":false,\"options\":[]}]";
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(ItemTaskNode.builder().id(4L).sort(1).metaSchema(schema).build());
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);

        handler.saveDraft(instance, 10L, 5L, Map.of("file", Map.of("fileId", "105")), null);

        ArgumentCaptor<ResourceBindBatchParamsBO> captor = ArgumentCaptor.forClass(ResourceBindBatchParamsBO.class);
        verify(resourceService).bindBizResources(captor.capture());
        assertThat(captor.getValue().getResourceIds()).containsExactly(105L);
    }

    @Test
    void saveDraft_nonClaimedOrWrongUser_throws() {
        TaskInstance pending = TaskInstance.builder().revision(0L).id(1L).status(TaskInstanceStatus.PENDING).build();
        assertThatThrownBy(() -> handler.saveDraft(pending, 10L, 5L, Map.of(), null))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("该任务不可暂存");

        TaskInstance otherAssignee = TaskInstance.builder().revision(0L).id(1L)
                .status(TaskInstanceStatus.CLAIMED).assigneeId(99L).build();
        assertThatThrownBy(() -> handler.saveDraft(otherAssignee, 10L, 5L, Map.of(), null))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("仅接取人可暂存任务");
    }

    @Test
    void submitDraft_validDraft_submitsAndClearsDraft() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .draftMetadata("{\"extra\":\"final\"}")
                .build();
        String schema = "[{\"key\":\"extra\",\"label\":\"说明\",\"type\":\"text\",\"required\":false,\"options\":[]}]";
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(ItemTaskNode.builder().id(4L).sort(1).metaSchema(schema).build());
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.insert(any(TaskSubmission.class))).thenAnswer(invocation -> {
            invocation.<TaskSubmission>getArgument(0).setId(902L);
            return 1;
        });

        var result = handler.submitDraft(instance, 10L, 5L);

        assertThat(result.getSubmissionId()).isEqualTo(902L);
        verify(taskSubmissionMapper).insert(any(TaskSubmission.class));
        verify(memberSubmissionStatisticsService).incrementSubmitCount(10L, 2L);
        verify(taskInstanceMapper, times(2)).update(isNull(), any());
    }

    @Test
    void submitDraft_nonClaimedOrMissingDraft_throws() {
        TaskInstance pending = TaskInstance.builder().revision(0L).id(1L).status(TaskInstanceStatus.PENDING).build();
        assertThatThrownBy(() -> handler.submitDraft(pending, 10L, 5L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("该任务不可提交");

        TaskInstance blankDraft = TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .draftMetadata("   ")
                .build();
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(ItemTaskNode.builder().id(4L).sort(1).metaSchema("[]").build());
        assertThatThrownBy(() -> handler.submitDraft(blankDraft, 10L, 5L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("没有可提交的暂存");
    }

    @Test
    void proxySubmit_futureTime_throws() {
        TaskInstance instance = pendingProxyInstance();

        assertThatThrownBy(() -> handler.proxySubmit(instance, 20L, 5L, 10L, Map.of(), null,
                LocalDateTime.now(clock).plusSeconds(1), "0"))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("提交时间不能晚于当前时间");
    }

    @Test
    void proxySubmit_revisionMismatch_throws() {
        TaskInstance instance = pendingProxyInstance();

        assertThatThrownBy(() -> handler.proxySubmit(instance, 20L, 5L, 10L, Map.of(), null,
                LocalDateTime.of(2025, 10, 1, 9, 30), "1"))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("该任务状态已变更");
    }

    @Test
    void proxySubmit_previousStageIncomplete_throws() {
        TaskInstance instance = pendingProxyInstance();
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(
                ItemTaskNode.builder().id(4L).sort(2).metaSchema("[]").build());
        when(taskInstanceMapper.selectItemStageNodeStatuses(List.of(3L))).thenReturn(List.of(
                new ItemStageNodeStatusBO(3L, 1L, "翻译", 1, 1, false),
                new ItemStageNodeStatusBO(3L, 4L, "嵌字", 2, 1, false)));

        assertThatThrownBy(() -> handler.proxySubmit(instance, 20L, 5L, 10L, Map.of(), null,
                LocalDateTime.of(2025, 10, 1, 9, 30), "0"))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("请先完成前置阶段");
    }

    @Test
    void shouldHandleDiscardDraftOptionalFileAndMissingTaskNode() {
        TaskInstance withDraft = TaskInstance.builder().id(1L).draftMetadata("{\"a\":\"1\"}").build();
        handler.discardDraft(withDraft);
        verify(taskInstanceMapper).update(isNull(), any());

        TaskInstance missingNodeInstance = TaskInstance.builder().revision(0L)
                .id(2L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(99L).build();
        when(itemTaskNodeMapper.selectById(99L)).thenReturn(null);
        assertThatThrownBy(() -> handler.submit(missingNodeInstance, 10L, 5L, Map.of(), null))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("任务节点不存在");

        TaskInstance optionalFileInstance = TaskInstance.builder().revision(0L)
                .id(3L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L).build();
        String schema = "[{\"key\":\"file\",\"label\":\"附件\",\"type\":\"file\",\"required\":false,\"options\":[]}]";
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(ItemTaskNode.builder().id(4L).sort(1).metaSchema(schema).build());
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.insert(any(TaskSubmission.class))).thenReturn(1);

        var result = handler.submit(optionalFileInstance, 10L, 5L, Map.of(), null);
        assertThat(result.getFormFields()).hasSize(1);
        assertThat(result.getFormFields().get(0)).containsEntry("file", null);
    }

    @Test
    void submit_persistsTrimmedHandoverNoteAndNormalizesBlankToNull() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(11L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L).build();
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(
                ItemTaskNode.builder().id(4L).sort(1).metaSchema("[]").build());
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.insert(any(TaskSubmission.class))).thenReturn(1);

        handler.submit(instance, 10L, 5L, Map.of(), "  译名统一为瑟蕾娜  ");

        ArgumentCaptor<TaskSubmission> captor = ArgumentCaptor.forClass(TaskSubmission.class);
        verify(taskSubmissionMapper).insert(captor.capture());
        assertThat(captor.getValue().getHandoverNote()).isEqualTo("译名统一为瑟蕾娜");

        handler.submit(instance, 10L, 5L, Map.of(), "   ");
        verify(taskSubmissionMapper, times(2)).insert(captor.capture());
        assertThat(captor.getValue().getHandoverNote()).isNull();
    }

    @Test
    void proxySubmit_persistsTrimmedHandoverNote() {
        TaskInstance instance = pendingProxyInstance();
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(
                ItemTaskNode.builder().id(4L).sort(1).metaSchema("[]").build());
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.insert(any(TaskSubmission.class))).thenReturn(1);

        handler.proxySubmit(instance, 20L, 5L, 10L, Map.of(), "  P14 已补图  ",
                LocalDateTime.of(2025, 10, 1, 9, 30), "0");

        ArgumentCaptor<TaskSubmission> captor = ArgumentCaptor.forClass(TaskSubmission.class);
        verify(taskSubmissionMapper).insert(captor.capture());
        assertThat(captor.getValue().getHandoverNote()).isEqualTo("P14 已补图");
    }

    @Test
    void submitDraft_copiesDraftHandoverNoteToSubmission() {
        TaskInstance instance = TaskInstance.builder().revision(0L)
                .id(12L).status(TaskInstanceStatus.CLAIMED).assigneeId(10L)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .draftMetadata("{}")
                .draftHandoverNote("  暂存的交接备注  ")
                .build();
        when(itemTaskNodeMapper.selectById(4L)).thenReturn(
                ItemTaskNode.builder().id(4L).sort(1).metaSchema("[]").build());
        when(taskInstanceMapper.update(isNull(), any())).thenReturn(1);
        when(taskSubmissionMapper.insert(any(TaskSubmission.class))).thenReturn(1);

        handler.submitDraft(instance, 10L, 5L);

        ArgumentCaptor<TaskSubmission> captor = ArgumentCaptor.forClass(TaskSubmission.class);
        verify(taskSubmissionMapper).insert(captor.capture());
        assertThat(captor.getValue().getHandoverNote()).isEqualTo("暂存的交接备注");
    }

    private TaskInstance pendingProxyInstance() {
        return TaskInstance.builder().revision(0L)
                .id(1L).status(TaskInstanceStatus.PENDING)
                .projectId(2L).itemId(3L).itemTaskNodeId(4L)
                .build();
    }
}
