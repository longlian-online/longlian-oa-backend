package online.longlian.app.usecase.mytask;

import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.common.TaskFormFieldBO;
import online.longlian.app.pojo.bo.common.TaskFormValuesResultBO;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.bo.workflow.mytask.MySubmissionParamsBO;
import online.longlian.app.pojo.bo.workflow.mytask.MySubmissionResultBO;
import online.longlian.app.pojo.bo.workflow.mytask.MySubmissionRowBO;
import online.longlian.app.pojo.bo.workflow.mytask.MySubmissionSearchParamsBO;
import online.longlian.app.pojo.bo.workflow.task.ItemStageNodeStatusBO;
import online.longlian.app.pojo.bo.workflow.task.TaskAttachmentResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceDetailResultBO;
import online.longlian.app.service.user.UserSummaryResolver;
import online.longlian.app.service.workflow.task.TaskAttachmentPresenter;
import online.longlian.app.service.workflow.task.TaskInstanceAssembler;
import online.longlian.app.service.workflow.task.form.TaskFormService;
import online.longlian.common.enumeration.TaskSubmissionStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MySubmissionServiceTest {

    @Mock
    private TaskSubmissionMapper taskSubmissionMapper;
    @Mock
    private TaskInstanceMapper taskInstanceMapper;
    @Mock
    private TaskFormService taskFormService;
    @Mock
    private TaskAttachmentPresenter taskAttachmentPresenter;
    @Mock
    private TaskInstanceAssembler taskInstanceAssembler;
    @Mock
    private UserSummaryResolver userSummaryResolver;

    private MySubmissionService service;

    @BeforeEach
    void setUp() {
        service = new MySubmissionService(
                taskSubmissionMapper,
                taskInstanceMapper,
                taskFormService,
                taskAttachmentPresenter,
                taskInstanceAssembler,
                userSummaryResolver);
    }

    private static MySubmissionRowBO row(long submissionId, long instanceId, long itemId, long nodeId,
                                         TaskSubmissionStatus status, int versionNo) {
        MySubmissionRowBO row = new MySubmissionRowBO();
        row.setSubmissionId(submissionId);
        row.setInstanceId(instanceId);
        row.setItemId(itemId);
        row.setProjectId(100L);
        row.setNodeId(nodeId);
        row.setProjectName("星尘旅社");
        row.setItemTitle("第 42 话");
        row.setNodeName("翻译");
        row.setStageSort(1);
        row.setMetaSchema("[{\"key\":\"note\",\"label\":\"备注\",\"type\":\"text\",\"required\":false,\"options\":[]}]");
        row.setMetadata("{\"note\":\"完成\"}");
        row.setVersionNo(versionNo);
        row.setStatus(status);
        row.setSubmittedAt(LocalDateTime.of(2026, 12, 5, 19, 30));
        return row;
    }

    private MySubmissionParamsBO params(TaskSubmissionStatus status, String keyword,
                                        SortDirection sortDirection, int pageNum, int pageSize) {
        return MySubmissionParamsBO.builder()
                .userId(7L)
                .orgId(9L)
                .status(status)
                .keyword(keyword)
                .sortDirection(sortDirection)
                .page(new PageParamsBO(pageNum, pageSize))
                .build();
    }

    @Test
    void returnsEmptyWhenTotalIsZero() {
        when(taskSubmissionMapper.selectMySubmissionCount(any())).thenReturn(0L);

        PageResultBO<MySubmissionResultBO> result = service.listMySubmissions(
                params(null, "  ", SortDirection.DESC, 1, 10));

        assertThat(result.getTotal()).isZero();
        assertThat(result.getList()).isEmpty();
        verify(taskSubmissionMapper, never()).selectMySubmissions(any(), anyInt(), anyInt());
        verify(taskInstanceMapper, never()).selectItemStageNodeStatuses(anyList());
    }

    @Test
    void returnsEmptyPageWhenOffsetExceedsTotal() {
        when(taskSubmissionMapper.selectMySubmissionCount(any())).thenReturn(5L);
        when(taskSubmissionMapper.selectMySubmissions(any(), eq(10), eq(10))).thenReturn(List.of());

        PageResultBO<MySubmissionResultBO> result = service.listMySubmissions(
                params(TaskSubmissionStatus.SUBMITTED, "100%_!test", SortDirection.ASC, 2, 10));

        assertThat(result.getTotal()).isEqualTo(5L);
        assertThat(result.getList()).isEmpty();

        ArgumentCaptor<MySubmissionSearchParamsBO> captor = ArgumentCaptor.forClass(MySubmissionSearchParamsBO.class);
        verify(taskSubmissionMapper).selectMySubmissionCount(captor.capture());
        MySubmissionSearchParamsBO captured = captor.getValue();
        assertThat(captured.getUserId()).isEqualTo(7L);
        assertThat(captured.getOrgId()).isEqualTo(9L);
        assertThat(captured.getStatusCode()).isEqualTo(TaskSubmissionStatus.SUBMITTED.getCode());
        assertThat(captured.getMatchPattern()).isEqualTo("%100!%!_!!test%");
        assertThat(captured.isDesc()).isFalse();
    }

    @Test
    void assemblesSlotLabelsFieldsAndRejectedReviewer() {
        MySubmissionRowBO submitted = row(1L, 11L, 21L, 31L, TaskSubmissionStatus.SUBMITTED, 2);
        MySubmissionRowBO rejected = row(2L, 11L, 21L, 31L, TaskSubmissionStatus.REJECTED, 1);
        rejected.setReviewerId(88L);
        rejected.setReviewedAt(LocalDateTime.of(2026, 12, 4, 21, 0));
        rejected.setReviewComment("第 5 页漏译");

        MySubmissionRowBO rejectedNoReviewer = row(3L, 12L, 21L, 32L, TaskSubmissionStatus.REJECTED, 1);
        rejectedNoReviewer.setReviewerId(null);
        rejectedNoReviewer.setReviewComment("无审核人记录");

        MySubmissionRowBO rejectedMissingUser = row(4L, 13L, 21L, 32L, TaskSubmissionStatus.REJECTED, 1);
        rejectedMissingUser.setReviewerId(99L);

        when(taskSubmissionMapper.selectMySubmissionCount(any())).thenReturn(4L);
        when(taskSubmissionMapper.selectMySubmissions(any(), eq(0), eq(10)))
                .thenReturn(List.of(submitted, rejected, rejectedNoReviewer, rejectedMissingUser));
        when(taskInstanceMapper.selectItemStageNodeStatuses(List.of(21L))).thenReturn(List.of(
                new ItemStageNodeStatusBO(21L, 31L, "翻译", 1, 1, true),
                new ItemStageNodeStatusBO(21L, 32L, "翻译", 1, 2, false),
                new ItemStageNodeStatusBO(21L, 33L, "翻译", 2, 1, false)));
        when(userSummaryResolver.resolveByIds(List.of(88L, 99L))).thenReturn(Map.of(
                88L, new UserSummaryBO(88L, "qingcha", "清茶", "q@example.com", 5L, "https://cdn/avatar.png")));

        List<TaskFormFieldBO> formFields = List.of(new TaskFormFieldBO("note", "备注", "text", false, List.of()));
        TaskFormValuesResultBO values = new TaskFormValuesResultBO(Map.of("note", "完成"), List.of());
        List<TaskInstanceDetailResultBO.TaskDisplayFieldResultBO> displayFields = List.of(
                new TaskInstanceDetailResultBO.TaskTextFieldResultBO("note", "备注", "text", "完成"));
        when(taskFormService.parseFields(any())).thenReturn(formFields);
        when(taskFormService.parseValues(eq(formFields), any())).thenReturn(values);
        when(taskAttachmentPresenter.present(any(), eq(9L), eq(List.of()))).thenReturn(Map.<Long, TaskAttachmentResultBO>of());
        when(taskInstanceAssembler.displayFields(formFields, values, Map.of())).thenReturn(displayFields);

        PageResultBO<MySubmissionResultBO> result = service.listMySubmissions(
                params(null, null, SortDirection.DESC, 1, 10));

        assertThat(result.getTotal()).isEqualTo(4L);
        assertThat(result.getList()).hasSize(4);

        MySubmissionResultBO first = result.getList().get(0);
        assertThat(first.getSubmissionId()).isEqualTo(1L);
        assertThat(first.getSlotIndex()).isEqualTo(1);
        assertThat(first.getSlotTotal()).isEqualTo(2);
        assertThat(first.getSerialStep()).isEqualTo(1);
        assertThat(first.getStatus()).isEqualTo("SUBMITTED");
        assertThat(first.getReviewer()).isNull();
        assertThat(first.getReviewComment()).isNull();
        assertThat(first.isUnreadable()).isFalse();
        assertThat(first.getFields()).hasSize(1);

        MySubmissionResultBO second = result.getList().get(1);
        assertThat(second.getStatus()).isEqualTo("REJECTED");
        assertThat(second.getReviewer().id()).isEqualTo("88");
        assertThat(second.getReviewer().nickname()).isEqualTo("清茶");
        assertThat(second.getReviewer().avatarUrl()).isEqualTo("https://cdn/avatar.png");
        assertThat(second.getReviewComment()).isEqualTo("第 5 页漏译");

        MySubmissionResultBO third = result.getList().get(2);
        assertThat(third.getSlotIndex()).isEqualTo(2);
        assertThat(third.getReviewer()).isNull();

        MySubmissionResultBO fourth = result.getList().get(3);
        assertThat(fourth.getReviewer().id()).isEqualTo("99");
        assertThat(fourth.getReviewer().nickname()).isNull();
    }

    @Test
    void marksUnreadableWhenLegacyMetadataCannotBeParsed() {
        MySubmissionRowBO corrupted = row(10L, 11L, 21L, 31L, TaskSubmissionStatus.RESET, 1);
        when(taskSubmissionMapper.selectMySubmissionCount(any())).thenReturn(1L);
        when(taskSubmissionMapper.selectMySubmissions(any(), eq(0), eq(10))).thenReturn(List.of(corrupted));
        when(taskInstanceMapper.selectItemStageNodeStatuses(List.of(21L))).thenReturn(List.of(
                new ItemStageNodeStatusBO(21L, 31L, "翻译", 1, 1, false)));
        when(taskFormService.parseFields(any())).thenThrow(new AppException(ResultCode.PARAM_ERROR, "提交字段存储无效"));

        PageResultBO<MySubmissionResultBO> result = service.listMySubmissions(
                params(null, null, null, 1, 10));

        assertThat(result.getList()).hasSize(1);
        MySubmissionResultBO item = result.getList().getFirst();
        assertThat(item.isUnreadable()).isTrue();
        assertThat(item.getFields()).isEmpty();
        assertThat(item.getStatus()).isEqualTo("RESET");
        verify(userSummaryResolver, never()).resolveByIds(any());
    }
}
