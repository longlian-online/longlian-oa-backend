package online.longlian.app.usecase.mytask;

import online.longlian.app.common.enumeration.MyTaskBucket;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.pojo.bo.workflow.task.ItemStageNodeStatusBO;
import online.longlian.app.pojo.bo.workflow.mytask.MyTaskParamsBO;
import online.longlian.app.pojo.bo.workflow.mytask.MyTaskRowBO;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.workflow.mytask.MyTaskResultBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.entity.TaskSubmission;
import online.longlian.common.enumeration.TaskSubmissionStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MyTaskServiceTest {

    @Mock
    private TaskInstanceMapper taskInstanceMapper;

    @Mock
    private TaskSubmissionMapper taskSubmissionMapper;

    private MyTaskService service;

    @BeforeEach
    void setUp() {
        service = new MyTaskService(taskInstanceMapper, taskSubmissionMapper);
    }

    private static MyTaskRowBO row(long instanceId, long itemId, String nodeName, int sort, int minute) {
        MyTaskRowBO row = new MyTaskRowBO();
        row.setInstanceId(instanceId);
        row.setItemId(itemId);
        row.setProjectId(100L);
        row.setItemTitle("第" + itemId + "话");
        row.setProjectName("企划");
        row.setNodeName(nodeName);
        row.setStageSort(sort);
        row.setClaimedAt(LocalDateTime.of(2026, 10, 14, 10, minute));
        return row;
    }

    private static ItemStageNodeStatusBO node(long itemId, long id, String name, int sort, boolean completed) {
        return new ItemStageNodeStatusBO(itemId, id, name, sort, 1, completed);
    }

    private MyTaskParamsBO params(MyTaskBucket bucket, int pageNum, int pageSize) {
        return MyTaskParamsBO.builder().userId(7L).orgId(9L).bucket(bucket)
                .sortDirection(SortDirection.ASC).page(new PageParamsBO(pageNum, pageSize)).build();
    }

    private void givenTwoItems() {
        // item 1: 线稿已完成 → 上色可提交；item 2: 线稿未完成 → 嵌字等「上色」（最近未完成前置）
        when(taskInstanceMapper.selectMyClaimedTasks(7L, 9L, false)).thenReturn(List.of(
                row(11, 1, "上色", 2, 1), row(21, 2, "嵌字", 3, 2), row(12, 1, "线稿复核", 1, 3)));
        when(taskInstanceMapper.selectItemStageNodeStatuses(anyList())).thenReturn(List.of(
                node(1, 1, "线稿复核", 1, true), node(1, 2, "上色", 2, false),
                node(2, 3, "线稿", 1, false), node(2, 4, "上色", 2, false), node(2, 5, "嵌字", 3, false)));
    }

    @Test
    void submittableBucket_keepsUnlockedInClaimOrder() {
        givenTwoItems();

        PageResultBO<MyTaskResultBO> result = service.listMyTasks(params(MyTaskBucket.SUBMITTABLE, 1, 5));

        assertThat(result.getTotal()).isEqualTo(2L);
        assertThat(result.getList()).extracting(MyTaskResultBO::getInstanceId).containsExactly(11L, 12L);
        assertThat(result.getList()).allMatch(vo -> vo.getWaitingStageName() == null);
    }

    @Test
    void waitingBucket_carriesWaitingStageName() {
        givenTwoItems();

        PageResultBO<MyTaskResultBO> result = service.listMyTasks(params(MyTaskBucket.WAITING, 1, 5));

        assertThat(result.getTotal()).isEqualTo(1L);
        MyTaskResultBO vo = result.getList().get(0);
        assertThat(vo.getInstanceId()).isEqualTo(21L);
        assertThat(vo.getWaitingStageName()).isEqualTo("上色");
        assertThat(vo.getItemId()).isEqualTo(2L);
        assertThat(vo.getProjectId()).isEqualTo(100L);
        assertThat(vo.getStageSort()).isEqualTo(3);
    }

    @Test
    void predecessorCompleted_movesToSubmittable() {
        when(taskInstanceMapper.selectMyClaimedTasks(7L, 9L, false)).thenReturn(List.of(row(21, 2, "嵌字", 2, 1)));
        when(taskInstanceMapper.selectItemStageNodeStatuses(anyList())).thenReturn(List.of(
                node(2, 3, "线稿", 1, true), node(2, 5, "嵌字", 2, false)));

        assertThat(service.listMyTasks(params(MyTaskBucket.WAITING, 1, 5)).getTotal()).isZero();
        assertThat(service.listMyTasks(params(MyTaskBucket.SUBMITTABLE, 1, 5)).getList())
                .extracting(MyTaskResultBO::getInstanceId).containsExactly(21L);
    }

    @Test
    void pagesWithinBucket() {
        givenTwoItems();

        PageResultBO<MyTaskResultBO> page2 = service.listMyTasks(params(MyTaskBucket.SUBMITTABLE, 2, 1));
        PageResultBO<MyTaskResultBO> page3 = service.listMyTasks(params(MyTaskBucket.SUBMITTABLE, 3, 1));

        assertThat(page2.getTotal()).isEqualTo(2L);
        assertThat(page2.getList()).extracting(MyTaskResultBO::getInstanceId).containsExactly(12L);
        assertThat(page3.getList()).isEmpty();
    }

    @Test
    void descSortDirection_passedToMapper() {
        when(taskInstanceMapper.selectMyClaimedTasks(7L, 9L, true)).thenReturn(List.of());

        PageResultBO<MyTaskResultBO> result = service.listMyTasks(MyTaskParamsBO.builder().userId(7L).orgId(9L)
                .bucket(MyTaskBucket.SUBMITTABLE).sortDirection(SortDirection.DESC)
                .page(new PageParamsBO(1, 5)).build());

        assertThat(result.getTotal()).isZero();
        verify(taskInstanceMapper, never()).selectItemStageNodeStatuses(anyList());
    }

    @Test
    void waitingPredecessor_exposesSerialAndParallelSlot() {
        MyTaskRowBO claimed = row(21, 2, "校对", 4, 1);
        claimed.setNodeId(5L);
        when(taskInstanceMapper.selectMyClaimedTasks(7L, 9L, false)).thenReturn(List.of(claimed));
        when(taskInstanceMapper.selectItemStageNodeStatuses(anyList())).thenReturn(List.of(
                new ItemStageNodeStatusBO(2L, 1L, "校对", 1, 1, false),
                new ItemStageNodeStatusBO(2L, 2L, "校对", 2, 1, false),
                new ItemStageNodeStatusBO(2L, 3L, "翻译", 3, 1, false),
                new ItemStageNodeStatusBO(2L, 4L, "翻译", 3, 2, false),
                new ItemStageNodeStatusBO(2L, 5L, "校对", 4, 1, false)));

        MyTaskResultBO vo = service.listMyTasks(params(MyTaskBucket.WAITING, 1, 5)).getList().getFirst();

        assertThat(vo.getSlotIndex()).isEqualTo(1);
        assertThat(vo.getSlotTotal()).isEqualTo(1);
        assertThat(vo.getSerialStep()).isEqualTo(3);
        assertThat(vo.getWaitingStageName()).isEqualTo("翻译");
        assertThat(vo.getWaitingSlotIndex()).isEqualTo(1);
        assertThat(vo.getWaitingSlotTotal()).isEqualTo(2);
        assertThat(vo.getWaitingSerialStep()).isNull();
        assertThat(vo.isRejected()).isFalse();
        verifyNoInteractions(taskSubmissionMapper);
    }

    @Test
    void submittableBucket_marksCurrentClaimRejectedOnlyWhenLatestSubmissionRejectedByAssignee() {
        MyTaskRowBO rejectedTask = row(11, 1, "翻译", 1, 10);
        MyTaskRowBO resetAfterRejectTask = row(12, 1, "校对", 1, 10);
        MyTaskRowBO otherUserRejectedTask = row(13, 1, "润色", 1, 10);
        MyTaskRowBO reclaimedAfterRejectTask = row(14, 1, "嵌字", 1, 20);
        MyTaskRowBO freshTask = row(15, 1, "修图", 1, 10);
        when(taskInstanceMapper.selectMyClaimedTasks(7L, 9L, false)).thenReturn(List.of(
                rejectedTask, resetAfterRejectTask, otherUserRejectedTask, reclaimedAfterRejectTask, freshTask));
        when(taskInstanceMapper.selectItemStageNodeStatuses(anyList())).thenReturn(List.of(
                node(1, 1, "翻译", 1, false),
                node(1, 2, "校对", 1, false),
                node(1, 3, "润色", 1, false),
                node(1, 4, "嵌字", 1, false),
                node(1, 5, "修图", 1, false)));
        when(taskSubmissionMapper.selectLatestStatusByInstanceIds(List.of(11L, 12L, 13L, 14L, 15L))).thenReturn(List.of(
                // 11: 最新版本为本人提交且被打回，且打回时间不早于接取时间 -> true
                TaskSubmission.builder().taskInstanceId(11L).submitterId(7L).versionNo(2)
                        .status(TaskSubmissionStatus.REJECTED)
                        .reviewedAt(LocalDateTime.of(2026, 10, 14, 10, 15)).build(),
                TaskSubmission.builder().taskInstanceId(11L).submitterId(7L).versionNo(1)
                        .status(TaskSubmissionStatus.RESET)
                        .updatedAt(LocalDateTime.of(2026, 10, 14, 10, 12)).build(),
                // 12: 曾被打回但后续重提并自行重置，最新为 RESET -> false
                TaskSubmission.builder().taskInstanceId(12L).submitterId(7L).versionNo(2)
                        .status(TaskSubmissionStatus.RESET)
                        .updatedAt(LocalDateTime.of(2026, 10, 14, 10, 16)).build(),
                TaskSubmission.builder().taskInstanceId(12L).submitterId(7L).versionNo(1)
                        .status(TaskSubmissionStatus.REJECTED)
                        .reviewedAt(LocalDateTime.of(2026, 10, 14, 10, 12)).build(),
                // 13: 他人提交被打回后放弃，再由当前用户新接取 -> false
                TaskSubmission.builder().taskInstanceId(13L).submitterId(99L).versionNo(1)
                        .status(TaskSubmissionStatus.REJECTED)
                        .reviewedAt(LocalDateTime.of(2026, 10, 14, 10, 15)).build(),
                // 14: 本人被打回后放弃并在打回时间之后重新接取 -> false
                TaskSubmission.builder().taskInstanceId(14L).submitterId(7L).versionNo(1)
                        .status(TaskSubmissionStatus.REJECTED)
                        .reviewedAt(LocalDateTime.of(2026, 10, 14, 10, 15)).build()));

        PageResultBO<MyTaskResultBO> result = service.listMyTasks(params(MyTaskBucket.SUBMITTABLE, 1, 5));

        assertThat(result.getList()).extracting(MyTaskResultBO::getInstanceId, MyTaskResultBO::isRejected)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(11L, true),
                        org.assertj.core.groups.Tuple.tuple(12L, false),
                        org.assertj.core.groups.Tuple.tuple(13L, false),
                        org.assertj.core.groups.Tuple.tuple(14L, false),
                        org.assertj.core.groups.Tuple.tuple(15L, false));
    }

    @Test
    void submittableBucket_handlesNullClaimedAtAndFallbackRejectionTimestamps() {
        MyTaskRowBO nullClaimedAt = row(21, 1, "翻译", 1, 10);
        nullClaimedAt.setClaimedAt(null);
        MyTaskRowBO fallbackUpdatedAt = row(22, 1, "校对", 1, 10);
        MyTaskRowBO fallbackCreatedAt = row(23, 1, "嵌字", 1, 10);
        when(taskInstanceMapper.selectMyClaimedTasks(7L, 9L, false)).thenReturn(List.of(
                nullClaimedAt, fallbackUpdatedAt, fallbackCreatedAt));
        when(taskInstanceMapper.selectItemStageNodeStatuses(anyList())).thenReturn(List.of(
                node(1, 1, "翻译", 1, false),
                node(1, 2, "校对", 1, false),
                node(1, 3, "嵌字", 1, false)));
        when(taskSubmissionMapper.selectLatestStatusByInstanceIds(List.of(21L, 22L, 23L))).thenReturn(List.of(
                TaskSubmission.builder().taskInstanceId(21L).submitterId(7L).versionNo(1)
                        .status(TaskSubmissionStatus.REJECTED).build(),
                TaskSubmission.builder().taskInstanceId(22L).submitterId(7L).versionNo(1)
                        .status(TaskSubmissionStatus.REJECTED)
                        .updatedAt(LocalDateTime.of(2026, 10, 14, 10, 12)).build(),
                TaskSubmission.builder().taskInstanceId(23L).submitterId(7L).versionNo(1)
                        .status(TaskSubmissionStatus.REJECTED)
                        .createdAt(LocalDateTime.of(2026, 10, 14, 10, 12)).build()));

        PageResultBO<MyTaskResultBO> result = service.listMyTasks(params(MyTaskBucket.SUBMITTABLE, 1, 5));

        assertThat(result.getList()).extracting(MyTaskResultBO::getInstanceId, MyTaskResultBO::isRejected)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(21L, true),
                        org.assertj.core.groups.Tuple.tuple(22L, true),
                        org.assertj.core.groups.Tuple.tuple(23L, true));

        var keyset = service.listMyTasksKeyset(new online.longlian.app.pojo.bo.workflow.mytask.MyTaskKeysetParamsBO(
                7L, 9L, MyTaskBucket.SUBMITTABLE, 100L, 200L, null, null, 20));
        assertThat(keyset.list()).isEmpty();
    }
}
