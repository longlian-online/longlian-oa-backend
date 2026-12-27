package online.longlian.app.usecase.notification;

import online.longlian.app.mapper.*;
import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceRefBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResolveParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResultBO;
import online.longlian.app.pojo.bo.workflow.task.ItemStageNodeStatusBO;
import online.longlian.app.pojo.entity.*;
import online.longlian.app.usecase.notification.spec.*;
import online.longlian.common.enumeration.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationSourceResolverTest {
    @Mock TaskInstanceMapper tasks;
    @Mock TaskSubmissionMapper submissions;
    @Mock ItemMapper items;
    @Mock ProjectMapper projects;
    @Mock GroupApplicationMapper applications;
    @Mock DeletionRequestMapper deletions;
    @Mock UserMapper users;
    NotificationSourceResolver resolver;

    @BeforeEach
    void setUp() {
        TaskNotificationQuerySupport querySupport = new TaskNotificationQuerySupport(tasks, items, projects);
        CollaborationNotificationRegistry registry = new CollaborationNotificationRegistry(List.of(
                new TaskReadyNotificationSpec(querySupport),
                new TaskAssignedNotificationSpec(querySupport),
                new TaskRejectedNotificationSpec(submissions, querySupport),
                new ItemCompletedNotificationSpec(querySupport),
                new JoinApplicationNotificationSpec(applications, users),
                new DeletionRequestNotificationSpec(deletions, users, querySupport),
                new ProjectLeaderTransferredNotificationSpec(querySupport),
                new TaskCompletedNotificationSpec(querySupport),
                new ProjectMaintainerGrantedNotificationSpec(querySupport),
                new ProjectMaintainerRevokedNotificationSpec(querySupport)));
        resolver = new NotificationSourceResolver(registry);
    }

    @Test
    void shouldResolveRejectedSubmissionToTaskInstanceWithItsOwnComment() {
        when(submissions.selectBatchIds(anyCollection())).thenReturn(List.of(
                TaskSubmission.builder().id(501L).taskInstanceId(7L).status(TaskSubmissionStatus.REJECTED)
                        .reviewComment("  第三页缺图  ").build()));
        when(tasks.selectBatchIds(anyCollection())).thenReturn(List.of(TaskInstance.builder().id(7L)
                .itemId(8L).projectId(9L).itemTaskNodeId(11L).status(TaskInstanceStatus.CLAIMED).assigneeId(20L).build()));
        when(items.selectBatchIds(anyCollection())).thenReturn(List.of(
                Item.builder().id(8L).projectId(9L).title("项目").build()));
        when(projects.selectList(any())).thenReturn(List.of(
                Project.builder().id(9L).orgId(1L).title("企划").thumbnailFileId(20L).coverFileId(21L).build()));
        when(tasks.selectItemStageNodeStatuses(anyList())).thenReturn(List.of(
                new ItemStageNodeStatusBO(8L, 11L, "翻译", 2, 1, false),
                new ItemStageNodeStatusBO(8L, 12L, "翻译", 1, 1, false)));

        Map<Long, NotificationResolvedSourceBO> result = resolver.resolve(new NotificationSourceResolveParamsBO(1L, List.of(
                new NotificationSourceRefBO(1L, InboxNotificationKind.TASK_REJECTED, 501L))));

        NotificationSourceResultBO source = result.get(1L).getSource();
        assertThat(source.getTaskInstanceId()).isEqualTo(7L);
        assertThat(source.getReviewComment()).isEqualTo("第三页缺图");
        assertThat(source.getTaskSlot().getSerialStep()).isEqualTo(2);
        assertThat(source.getItemId()).isEqualTo(8L);
        assertThat(source.getProjectId()).isEqualTo(9L);
        assertThat(result.get(1L).getImageResourceIds()).containsExactly(20L, 21L);
        verify(tasks).selectBatchIds(List.of(7L));
    }

    /** 同一任务后续已有新提交时，旧打回通知仍读被绑定的那一版意见。 */
    @Test
    void shouldKeepCommentOfTheRejectedSubmissionVersion() {
        when(submissions.selectBatchIds(anyCollection())).thenReturn(List.of(
                TaskSubmission.builder().id(501L).taskInstanceId(7L).status(TaskSubmissionStatus.REJECTED)
                        .reviewComment("旧版意见").build()));
        when(tasks.selectBatchIds(anyCollection())).thenReturn(List.of(TaskInstance.builder().id(7L)
                .itemId(8L).projectId(9L).itemTaskNodeId(11L).build()));
        when(items.selectBatchIds(anyCollection())).thenReturn(List.of(
                Item.builder().id(8L).projectId(9L).title("项目").build()));
        when(projects.selectList(any())).thenReturn(List.of(Project.builder().id(9L).orgId(1L).title("企划").build()));
        when(tasks.selectItemStageNodeStatuses(anyList())).thenReturn(List.of(
                new ItemStageNodeStatusBO(8L, 11L, "翻译", 1, 1, false)));

        Map<Long, NotificationResolvedSourceBO> result = resolver.resolve(new NotificationSourceResolveParamsBO(1L, List.of(
                new NotificationSourceRefBO(1L, InboxNotificationKind.TASK_REJECTED, 501L))));

        assertThat(result.get(1L).getSource().getReviewComment()).isEqualTo("旧版意见");
        verify(submissions).selectBatchIds(List.of(501L));
    }

    /** 打回意见为空时读视图返回 null，邮件与站内信都只显示固定文案。 */
    @Test
    void shouldResolveRejectedSubmissionWithoutCommentAsNull() {
        when(submissions.selectBatchIds(anyCollection())).thenReturn(List.of(
                TaskSubmission.builder().id(501L).taskInstanceId(7L).status(TaskSubmissionStatus.REJECTED)
                        .reviewComment("   ").build()));
        when(tasks.selectBatchIds(anyCollection())).thenReturn(List.of(TaskInstance.builder().id(7L)
                .itemId(8L).projectId(9L).itemTaskNodeId(11L).build()));
        when(items.selectBatchIds(anyCollection())).thenReturn(List.of(
                Item.builder().id(8L).projectId(9L).title("项目").build()));
        when(projects.selectList(any())).thenReturn(List.of(Project.builder().id(9L).orgId(1L).title("企划").build()));
        when(tasks.selectItemStageNodeStatuses(anyList())).thenReturn(List.of(
                new ItemStageNodeStatusBO(8L, 11L, "翻译", 1, 1, false)));

        Map<Long, NotificationResolvedSourceBO> result = resolver.resolve(new NotificationSourceResolveParamsBO(1L, List.of(
                new NotificationSourceRefBO(1L, InboxNotificationKind.TASK_REJECTED, 501L))));

        assertThat(result.get(1L).getSource().getReviewComment()).isNull();
        assertThat(result.get(1L).getSource().getTaskInstanceId()).isEqualTo(7L);
    }

    @Test
    void shouldMarkRejectedSourceUnavailableWhenSubmissionNotRejectedOrRelationshipsMissing() {
        when(submissions.selectBatchIds(anyCollection())).thenReturn(List.of(
                TaskSubmission.builder().id(501L).taskInstanceId(7L).status(TaskSubmissionStatus.SUBMITTED).build(),
                TaskSubmission.builder().id(502L).taskInstanceId(7L).status(TaskSubmissionStatus.REJECTED).build(),
                TaskSubmission.builder().id(503L).taskInstanceId(99L).status(TaskSubmissionStatus.REJECTED).build()));
        when(tasks.selectBatchIds(anyCollection())).thenReturn(List.of(TaskInstance.builder().id(7L)
                .itemId(8L).projectId(9L).itemTaskNodeId(11L).build()));
        when(items.selectBatchIds(anyCollection())).thenReturn(List.of(
                Item.builder().id(8L).projectId(9L).title("项目").build()));
        when(projects.selectList(any())).thenReturn(List.of());

        Map<Long, NotificationResolvedSourceBO> result = resolver.resolve(new NotificationSourceResolveParamsBO(1L, List.of(
                new NotificationSourceRefBO(1L, InboxNotificationKind.TASK_REJECTED, 501L),
                new NotificationSourceRefBO(2L, InboxNotificationKind.TASK_REJECTED, 502L),
                new NotificationSourceRefBO(3L, InboxNotificationKind.TASK_REJECTED, 999L))));

        for (long id : List.of(1L, 2L, 3L)) {
            assertThat(result.get(id).getSource()).isNull();
            assertThat(result.get(id).getImageResourceIds()).isEmpty();
        }
    }

    @Test
    void shouldNotReadSourcesForEmptyInbox() {
        assertThat(resolver.resolve(new NotificationSourceResolveParamsBO(1L, List.of()))).isEmpty();
        verifyNoInteractions(tasks, items, projects);
    }

    @Test
    void shouldResolveSameNumericIdByKindAndRetainHistoricalTaskAfterReassignment() {
        when(tasks.selectBatchIds(anyCollection())).thenReturn(List.of(TaskInstance.builder().id(7L)
                .itemId(8L).projectId(9L).itemTaskNodeId(11L).status(TaskInstanceStatus.COMPLETED).assigneeId(99L).build()));
        when(items.selectBatchIds(anyCollection())).thenReturn(List.of(
                Item.builder().id(7L).projectId(10L).title("完成项目").build(),
                Item.builder().id(8L).projectId(9L).title("任务项目").build()));
        when(projects.selectList(any())).thenReturn(List.of(
                Project.builder().id(9L).orgId(1L).title("任务企划").status(ProjectStatus.ARCHIVED)
                        .thumbnailFileId(20L).coverFileId(21L).build(),
                Project.builder().id(10L).orgId(1L).title("完成企划").build()));
        when(tasks.selectItemStageNodeStatuses(anyList())).thenReturn(List.of(
                new ItemStageNodeStatusBO(8L, 11L, "翻译", 2, 1, true),
                new ItemStageNodeStatusBO(8L, 12L, "翻译", 1, 1, true)));
        Map<Long, NotificationResolvedSourceBO> result = resolver.resolve(new NotificationSourceResolveParamsBO(1L, List.of(
                new NotificationSourceRefBO(1L, InboxNotificationKind.TASK_READY, 7L),
                new NotificationSourceRefBO(2L, InboxNotificationKind.ITEM_COMPLETED, 7L),
                new NotificationSourceRefBO(3L, InboxNotificationKind.TASK_ASSIGNED, 7L),
                new NotificationSourceRefBO(4L, InboxNotificationKind.TASK_COMPLETED, 7L))));
        assertThat(result.get(1L).getSource().getItemId()).isEqualTo(8L);
        assertThat(result.get(1L).getSource().getProjectId()).isEqualTo(9L);
        assertThat(result.get(1L).getSource().getTaskSlot().getSerialStep()).isEqualTo(2);
        assertThat(result.get(2L).getSource().getItemId()).isEqualTo(7L);
        assertThat(result.get(2L).getSource().getProjectId()).isEqualTo(10L);
        assertThat(result.get(2L).getSource().getTaskSlot()).isNull();
        assertThat(result.get(3L).getSource()).isEqualTo(result.get(1L).getSource());
        assertThat(result.get(4L).getSource()).isEqualTo(result.get(1L).getSource());
        assertThat(result.get(4L).getLabel()).isEqualTo("任务完成");
        assertThat(result.get(4L).getMessage()).isEqualTo("「任务企划 · 任务项目」的「翻译（第 2 步）」已完成。");
        assertThat(result.get(4L).getTargetPath()).isEqualTo("/dashboard/planning/9/items/8?taskInstanceId=7");
        assertThat(result.get(4L).getImageResourceIds()).containsExactly(20L, 21L);
        assertThat(result.get(1L).getImageResourceIds()).containsExactly(20L, 21L);
        verify(tasks, times(3)).selectBatchIds(List.of(7L));
        verify(items, atLeastOnce()).selectBatchIds(anyCollection());
        verify(projects, atLeastOnce()).selectList(any());
    }

    @Test
    void shouldPreserveReviewTextWhenOptionalImagesAreUnavailable() {
        when(applications.selectBatchIds(anyCollection())).thenReturn(List.of(
                GroupApplication.builder().id(4L).orgId(1L).nickname("  小周  ").username("zhou").build(),
                GroupApplication.builder().id(5L).orgId(2L).nickname("别人").build()));
        when(deletions.selectBatchIds(anyCollection())).thenReturn(List.of(
                DeletionRequest.builder().id(8L).orgId(1L).requesterId(3L).projectId(10L)
                        .targetType(DeletionTargetType.ITEM).targetTitle(" 第一章 ").build(),
                DeletionRequest.builder().id(9L).orgId(1L).requesterId(99L).projectId(10L)
                        .targetType(DeletionTargetType.PROJECT).targetTitle("失踪").build()));
        when(users.selectBatchIds(anyCollection())).thenReturn(List.of(
                User.builder().id(3L).nickname("").username("申请人").build()));

        Map<Long, NotificationResolvedSourceBO> result = resolver.resolve(new NotificationSourceResolveParamsBO(1L, List.of(
                new NotificationSourceRefBO(1L, InboxNotificationKind.JOIN_APPLICATION, 4L),
                new NotificationSourceRefBO(2L, InboxNotificationKind.JOIN_APPLICATION, 5L),
                new NotificationSourceRefBO(3L, InboxNotificationKind.DELETION_REQUEST, 8L),
                new NotificationSourceRefBO(4L, InboxNotificationKind.DELETION_REQUEST, 9L))));

        assertThat(result.get(1L).getSource().getApplicantName()).isEqualTo("小周");
        assertThat(result.get(1L).getImageResourceIds()).isEmpty();
        assertThat(result.get(2L).getSource()).isNull();
        assertThat(result.get(3L).getSource().getRequesterName()).isEqualTo("申请人");
        assertThat(result.get(3L).getSource().getTargetType()).isEqualTo("ITEM");
        assertThat(result.get(3L).getSource().getTargetTitle()).isEqualTo("第一章");
        assertThat(result.get(3L).getImageResourceIds()).isEmpty();
        assertThat(result.get(4L).getSource()).isNull();
        verifyNoInteractions(tasks, items);
    }

    @Test
    void shouldUseProjectThumbnailBeforeCoverForBothDeletionTargetTypes() {
        when(deletions.selectBatchIds(anyCollection())).thenReturn(List.of(
                DeletionRequest.builder().id(8L).orgId(1L).requesterId(3L).projectId(9L)
                        .targetType(DeletionTargetType.ITEM).targetTitle("第一章").build(),
                DeletionRequest.builder().id(10L).orgId(1L).requesterId(3L).projectId(9L)
                        .targetType(DeletionTargetType.PROJECT).targetTitle("企划").build()));
        when(users.selectBatchIds(anyCollection())).thenReturn(List.of(
                User.builder().id(3L).username("申请人").build()));
        when(projects.selectList(any())).thenReturn(List.of(
                Project.builder().id(9L).orgId(1L).thumbnailFileId(20L).coverFileId(21L).build()));

        var result = resolver.resolve(new NotificationSourceResolveParamsBO(1L, List.of(
                new NotificationSourceRefBO(1L, InboxNotificationKind.DELETION_REQUEST, 8L),
                new NotificationSourceRefBO(2L, InboxNotificationKind.DELETION_REQUEST, 10L))));

        assertThat(result.get(1L).getImageResourceIds()).containsExactly(20L, 21L);
        assertThat(result.get(2L).getImageResourceIds()).containsExactly(20L, 21L);
        assertThat(result.get(1L).getSource().getTargetTitle()).isEqualTo("第一章");
        verifyNoInteractions(tasks, items);
    }

    @Test
    void shouldUseOnlyLinkedApplicantAvatarAndKeepApplicationsWithoutAvatarsReadable() {
        when(applications.selectBatchIds(anyCollection())).thenReturn(List.of(
                GroupApplication.builder().id(4L).orgId(1L).userId(3L).nickname("入组申请人").build(),
                GroupApplication.builder().id(5L).orgId(2L).userId(8L).nickname("其他组织").build(),
                GroupApplication.builder().id(6L).orgId(1L).nickname("注册待审").build(),
                GroupApplication.builder().id(7L).orgId(1L).userId(4L).nickname("没有头像").build(),
                GroupApplication.builder().id(8L).orgId(1L).userId(5L).nickname("空头像").build(),
                GroupApplication.builder().id(9L).orgId(1L).userId(6L).nickname("用户已删除").build()));
        when(users.selectBatchIds(anyCollection())).thenReturn(List.of(
                User.builder().id(3L).avatarFileId(20L).build(),
                User.builder().id(4L).build(),
                User.builder().id(5L).avatarFileId(0L).build()));

        var result = resolver.resolve(new NotificationSourceResolveParamsBO(1L, List.of(
                new NotificationSourceRefBO(1L, InboxNotificationKind.JOIN_APPLICATION, 4L),
                new NotificationSourceRefBO(2L, InboxNotificationKind.JOIN_APPLICATION, 5L),
                new NotificationSourceRefBO(3L, InboxNotificationKind.JOIN_APPLICATION, 6L),
                new NotificationSourceRefBO(4L, InboxNotificationKind.JOIN_APPLICATION, 7L),
                new NotificationSourceRefBO(5L, InboxNotificationKind.JOIN_APPLICATION, 8L),
                new NotificationSourceRefBO(6L, InboxNotificationKind.JOIN_APPLICATION, 9L))));

        assertThat(result.get(1L).getImageResourceIds()).containsExactly(20L);
        assertThat(result.get(2L).getSource()).isNull();
        for (long id : List.of(3L, 4L, 5L, 6L)) {
            assertThat(result.get(id).getSource()).isNotNull();
            assertThat(result.get(id).getImageResourceIds()).isEmpty();
        }
        verify(users).selectBatchIds(argThat(ids -> ids.size() == 4 && ids.containsAll(List.of(3L, 4L, 5L, 6L))));
        verifyNoInteractions(tasks, items, projects);
    }

    @Test
    void shouldUseUsernameWhenApplicantNicknameIsBlankAndIgnoreCoverWithoutThumbnail() {
        when(applications.selectBatchIds(anyCollection())).thenReturn(List.of(
                GroupApplication.builder().id(4L).orgId(1L).nickname(" ").username("  zhou  ").build(),
                GroupApplication.builder().id(5L).orgId(1L).nickname(" ").username(" ").build()));
        when(deletions.selectBatchIds(anyCollection())).thenReturn(List.of(
                DeletionRequest.builder().id(8L).orgId(1L).requesterId(3L).projectId(9L)
                        .targetType(DeletionTargetType.PROJECT).targetTitle("企划").build()));
        when(users.selectBatchIds(anyCollection())).thenReturn(List.of(
                User.builder().id(3L).username("申请人").build()));
        when(projects.selectList(any())).thenReturn(List.of(
                Project.builder().id(9L).thumbnailFileId(0L).coverFileId(21L).build()));

        var result = resolver.resolve(new NotificationSourceResolveParamsBO(1L, List.of(
                new NotificationSourceRefBO(1L, InboxNotificationKind.JOIN_APPLICATION, 4L),
                new NotificationSourceRefBO(2L, InboxNotificationKind.JOIN_APPLICATION, 5L),
                new NotificationSourceRefBO(3L, InboxNotificationKind.DELETION_REQUEST, 8L))));

        assertThat(result.get(1L).getSource().getApplicantName()).isEqualTo("zhou");
        assertThat(result.get(2L).getSource()).isNull();
        assertThat(result.get(3L).getImageResourceIds()).containsExactly(21L);
    }

    @Test
    void shouldInvalidateOnlyMissingOrInconsistentRelationships() {
        when(tasks.selectBatchIds(anyCollection())).thenReturn(List.of(
                TaskInstance.builder().id(1L).itemId(7L).projectId(9L).itemTaskNodeId(101L).build(),
                TaskInstance.builder().id(2L).itemId(7L).projectId(99L).itemTaskNodeId(101L).build(),
                TaskInstance.builder().id(3L).itemId(7L).projectId(9L).itemTaskNodeId(999L).build()));
        when(items.selectBatchIds(anyCollection())).thenReturn(List.of(Item.builder().id(7L).projectId(9L).title("项目").build()));
        when(projects.selectList(any())).thenReturn(List.of(Project.builder().id(9L).title("企划").build()));
        when(tasks.selectItemStageNodeStatuses(anyList())).thenReturn(List.of(
                new ItemStageNodeStatusBO(7L,101L,"翻译",1,1,false)));
        var result = resolver.resolve(new NotificationSourceResolveParamsBO(1L,List.of(
                new NotificationSourceRefBO(1L,InboxNotificationKind.TASK_READY,1L),
                new NotificationSourceRefBO(2L,InboxNotificationKind.TASK_READY,2L),
                new NotificationSourceRefBO(3L,InboxNotificationKind.TASK_READY,3L),
                new NotificationSourceRefBO(4L,InboxNotificationKind.ITEM_COMPLETED,999L))));
        assertThat(result.get(1L).getSource().getItemId()).isEqualTo(7L);
        for (long id : List.of(2L,3L,4L)) {
            assertThat(result.get(id).getSource()).isNull();
            assertThat(result.get(id).getImageResourceIds()).isEmpty();
        }
    }

    @Test
    void shouldPropagateDatabaseFailureRatherThanMaskSourceAsMissing() {
        when(items.selectBatchIds(anyCollection())).thenThrow(new IllegalStateException("database offline"));
        assertThatThrownBy(() -> resolver.resolve(new NotificationSourceResolveParamsBO(1L,List.of(
                new NotificationSourceRefBO(1L,InboxNotificationKind.ITEM_COMPLETED,1L)))))
                .isInstanceOf(IllegalStateException.class).hasMessage("database offline");
    }
}
