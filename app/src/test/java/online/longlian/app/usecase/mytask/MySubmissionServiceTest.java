package online.longlian.app.usecase.mytask;

import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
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
import online.longlian.app.pojo.bo.workflow.task.TaskAttachmentResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceDetailResultBO;
import online.longlian.app.pojo.entity.TaskSubmission;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MySubmissionServiceTest {

    @Mock
    private TaskSubmissionMapper taskSubmissionMapper;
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
                taskFormService,
                taskAttachmentPresenter,
                taskInstanceAssembler,
                userSummaryResolver);
    }

    private static MySubmissionRowBO taskRow(long instanceId, long itemId, LocalDateTime latestSubmittedAt) {
        MySubmissionRowBO row = new MySubmissionRowBO();
        row.setInstanceId(instanceId);
        row.setItemId(itemId);
        row.setProjectId(100L);
        row.setProjectName("星尘旅社");
        row.setItemTitle("第 42 话");
        row.setNodeName("翻译");
        row.setMetaSchema("[{\"key\":\"note\",\"label\":\"备注\",\"type\":\"text\",\"required\":false,\"options\":[]}]");
        row.setLatestSubmittedAt(latestSubmittedAt);
        return row;
    }

    private static TaskSubmission submission(long id, long instanceId, int versionNo,
                                             TaskSubmissionStatus status, LocalDateTime createdAt,
                                             Long reviewerId, String reviewComment) {
        return TaskSubmission.builder()
                .id(id)
                .taskInstanceId(instanceId)
                .versionNo(versionNo)
                .status(status)
                .metadata("{\"note\":\"v" + versionNo + "\"}")
                .createdAt(createdAt)
                .reviewerId(reviewerId)
                .reviewedAt(reviewComment == null ? null : createdAt.plusHours(2))
                .reviewComment(reviewComment)
                .build();
    }

    private MySubmissionParamsBO params(String keyword, SortDirection sortDirection, int pageNum, int pageSize) {
        return MySubmissionParamsBO.builder()
                .userId(7L)
                .orgId(9L)
                .keyword(keyword)
                .sortDirection(sortDirection)
                .page(new PageParamsBO(pageNum, pageSize))
                .build();
    }

    @Test
    void returnsEmptyWhenTotalIsZero() {
        when(taskSubmissionMapper.selectMySubmissionCount(any())).thenReturn(0L);

        PageResultBO<MySubmissionResultBO> result = service.listMySubmissions(
                params("  ", SortDirection.DESC, 1, 10));

        assertThat(result.getTotal()).isZero();
        assertThat(result.getList()).isEmpty();
        verify(taskSubmissionMapper, never()).selectMySubmissions(any(), anyInt(), anyInt());
    }

    @Test
    void returnsEmptyPageWhenOffsetExceedsTotal() {
        when(taskSubmissionMapper.selectMySubmissionCount(any())).thenReturn(5L);
        when(taskSubmissionMapper.selectMySubmissions(any(), eq(10), eq(10))).thenReturn(List.of());

        PageResultBO<MySubmissionResultBO> result = service.listMySubmissions(
                params("100%_!test", SortDirection.ASC, 2, 10));

        assertThat(result.getTotal()).isEqualTo(5L);
        assertThat(result.getList()).isEmpty();

        ArgumentCaptor<MySubmissionSearchParamsBO> captor = ArgumentCaptor.forClass(MySubmissionSearchParamsBO.class);
        verify(taskSubmissionMapper).selectMySubmissionCount(captor.capture());
        MySubmissionSearchParamsBO captured = captor.getValue();
        assertThat(captured.getUserId()).isEqualTo(7L);
        assertThat(captured.getOrgId()).isEqualTo(9L);
        assertThat(captured.getMatchPattern()).isEqualTo("%100!%!_!!test%");
        assertThat(captured.isDesc()).isFalse();
    }

    @Test
    void groupsSubmissionsByTaskInstanceWithReviewNotes() {
        LocalDateTime t1 = LocalDateTime.of(2026, 12, 4, 19, 0);
        LocalDateTime t2 = LocalDateTime.of(2026, 12, 5, 19, 30);
        MySubmissionRowBO row1 = taskRow(11L, 21L, t2);
        MySubmissionRowBO row2 = taskRow(12L, 21L, t1);

        TaskSubmission s2 = submission(2L, 11L, 2, TaskSubmissionStatus.SUBMITTED, t2, null, null);
        TaskSubmission s1 = submission(1L, 11L, 1, TaskSubmissionStatus.REJECTED, t1, 88L, "第 5 页漏译");
        TaskSubmission s3 = submission(3L, 12L, 1, TaskSubmissionStatus.REJECTED, t1, null, "无审核人意见");
        TaskSubmission s4 = submission(4L, 12L, 0, TaskSubmissionStatus.REJECTED, t1.minusHours(1), 99L, "已删审核人");

        when(taskSubmissionMapper.selectMySubmissionCount(any())).thenReturn(2L);
        when(taskSubmissionMapper.selectMySubmissions(any(), eq(0), eq(10))).thenReturn(List.of(row1, row2));
        when(taskSubmissionMapper.selectMySubmissionsByInstanceIds(7L, List.of(11L, 12L)))
                .thenReturn(List.of(s2, s1, s3, s4));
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
                params(null, SortDirection.DESC, 1, 10));

        assertThat(result.getTotal()).isEqualTo(2L);
        assertThat(result.getList()).hasSize(2);

        MySubmissionResultBO firstTask = result.getList().get(0);
        assertThat(firstTask.getInstanceId()).isEqualTo(11L);
        assertThat(firstTask.getLatestSubmittedAt()).isEqualTo(t2);
        assertThat(firstTask.getSubmissionCount()).isEqualTo(2);
        assertThat(firstTask.getSubmissions()).hasSize(2);
        assertThat(firstTask.getSubmissions().get(0).getVersionNo()).isEqualTo(2);
        assertThat(firstTask.getSubmissions().get(0).getReviewComment()).isNull();
        assertThat(firstTask.getSubmissions().get(1).getVersionNo()).isEqualTo(1);
        assertThat(firstTask.getSubmissions().get(1).getReviewer().nickname()).isEqualTo("清茶");
        assertThat(firstTask.getSubmissions().get(1).getReviewComment()).isEqualTo("第 5 页漏译");

        MySubmissionResultBO secondTask = result.getList().get(1);
        assertThat(secondTask.getSubmissions().get(0).getReviewer()).isNull();
        assertThat(secondTask.getSubmissions().get(1).getReviewer().id()).isEqualTo("99");
        assertThat(secondTask.getSubmissions().get(1).getReviewer().nickname()).isNull();
    }

    @Test
    void isolatesCorruptedSchemaAndMetadataPerSubmission() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 5, 19, 30);
        MySubmissionRowBO brokenSchemaRow = taskRow(11L, 21L, now);
        brokenSchemaRow.setMetaSchema("invalid");
        MySubmissionRowBO brokenMetadataRow = taskRow(12L, 21L, now.minusHours(1));

        TaskSubmission s1 = submission(1L, 11L, 1, TaskSubmissionStatus.RESET, now, null, null);
        TaskSubmission s2 = submission(2L, 12L, 1, TaskSubmissionStatus.SUBMITTED, now.minusHours(1), null, null);

        when(taskSubmissionMapper.selectMySubmissionCount(any())).thenReturn(2L);
        when(taskSubmissionMapper.selectMySubmissions(any(), eq(0), eq(10)))
                .thenReturn(List.of(brokenSchemaRow, brokenMetadataRow));
        when(taskSubmissionMapper.selectMySubmissionsByInstanceIds(7L, List.of(11L, 12L)))
                .thenReturn(List.of(s1, s2));

        List<TaskFormFieldBO> validFields = List.of(new TaskFormFieldBO("note", "备注", "text", false, List.of()));
        when(taskFormService.parseFields("invalid"))
                .thenThrow(new AppException(ResultCode.PARAM_ERROR, "提交字段存储无效"));
        when(taskFormService.parseFields(brokenMetadataRow.getMetaSchema())).thenReturn(validFields);
        when(taskFormService.parseValues(eq(validFields), any()))
                .thenThrow(new AppException(ResultCode.PARAM_ERROR, "提交内容存储无效"));

        PageResultBO<MySubmissionResultBO> result = service.listMySubmissions(
                params(null, null, 1, 10));

        assertThat(result.getList()).hasSize(2);
        assertThat(result.getList().get(0).getSubmissions().getFirst().isUnreadable()).isTrue();
        assertThat(result.getList().get(0).getSubmissions().getFirst().getFields()).isEmpty();
        assertThat(result.getList().get(1).getSubmissions().getFirst().isUnreadable()).isTrue();
        verify(userSummaryResolver, never()).resolveByIds(any());
    }

    @Test
    void mapperDefaultMethodShortCircuitsOnNullOrEmptyInstanceIds() {
        TaskSubmissionMapper realDefaultMapper = org.mockito.Mockito.mock(
                TaskSubmissionMapper.class, org.mockito.Mockito.CALLS_REAL_METHODS);

        assertThat(realDefaultMapper.selectMySubmissionsByInstanceIds(7L, null)).isEmpty();
        assertThat(realDefaultMapper.selectMySubmissionsByInstanceIds(7L, List.of())).isEmpty();
        verify(realDefaultMapper, never()).selectList(any());
    }
}
