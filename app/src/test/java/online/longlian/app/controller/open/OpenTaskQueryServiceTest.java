package online.longlian.app.controller.open;

import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.pojo.bo.project.ProjectAttachmentDownloadResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskAttachmentResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceDetailParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceDetailResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskSubmissionVersionResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskSubmissionVersionsParamsBO;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.vo.open.OpenReadUrlVO;
import online.longlian.app.pojo.vo.open.OpenSubmissionVersionVO;
import online.longlian.app.pojo.vo.open.OpenTaskDetailVO;
import online.longlian.app.service.workflow.task.TaskInstanceReadSupport;
import online.longlian.app.service.workflow.task.TaskInstanceService;
import online.longlian.app.service.workflow.task.stage.SlotLabels;
import online.longlian.common.enumeration.TaskInstanceStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OpenTaskQueryServiceTest {

    @Mock
    private TaskInstanceService taskInstanceService;

    @Mock
    private TaskInstanceReadSupport taskInstanceReadSupport;

    private OpenTaskQueryService openTaskQueryService;

    @BeforeEach
    void setUp() {
        openTaskQueryService = new OpenTaskQueryService(taskInstanceService, taskInstanceReadSupport);
    }

    @Test
    void shouldAssembleTaskDetailWithTextAndFileFields() {
        LocalDateTime submittedAt = LocalDateTime.of(2026, 3, 1, 14, 0, 0);
        TaskInstance instance = TaskInstance.builder()
                .id(100L).itemId(20L).projectId(30L)
                .status(TaskInstanceStatus.COMPLETED).revision(4L).build();
        when(taskInstanceReadSupport.loadTaskMetadata(100L)).thenReturn(
                new TaskInstanceReadSupport.TaskMetadata(
                        instance, "第1话", "企划A", new SlotLabels.Position(1, 2, 1), 2L));

        TaskAttachmentResultBO attachment = new TaskAttachmentResultBO();
        attachment.setId("900");
        attachment.setName("译稿.docx");
        attachment.setSizeText("12KB");

        TaskInstanceDetailResultBO detail = new TaskInstanceDetailResultBO();
        detail.setTask(new TaskInstanceDetailResultBO.TaskSummaryResultBO(
                "100", "翻译", 2, "4",
                new TaskInstanceDetailResultBO.TaskAssigneeResultBO("11", "译者A", "avatar")));
        detail.setSubmission(new TaskInstanceDetailResultBO.TaskSubmissionResultBO(
                "submitted", submittedAt,
                List.of(
                        new TaskInstanceDetailResultBO.TaskTextFieldResultBO("note", "备注", "text", "已完成"),
                        new TaskInstanceDetailResultBO.TaskFileFieldResultBO("doc", "译稿", "file", attachment),
                        new TaskInstanceDetailResultBO.TaskFileFieldResultBO("opt", "附表", "file", null))));
        when(taskInstanceService.getTaskInstanceDetail(any(TaskInstanceDetailParamsBO.class))).thenReturn(detail);

        OpenTaskDetailVO vo = openTaskQueryService.getTaskDetail(100L, 22L);

        assertThat(vo.getTaskInstanceId()).isEqualTo(100L);
        assertThat(vo.getName()).isEqualTo("翻译");
        assertThat(vo.getStage()).isEqualTo(2);
        assertThat(vo.getSlotIndex()).isEqualTo(1);
        assertThat(vo.getSlotTotal()).isEqualTo(2);
        assertThat(vo.getSerialStep()).isEqualTo(1);
        assertThat(vo.getItemId()).isEqualTo(20L);
        assertThat(vo.getItemTitle()).isEqualTo("第1话");
        assertThat(vo.getProjectId()).isEqualTo(30L);
        assertThat(vo.getProjectTitle()).isEqualTo("企划A");
        assertThat(vo.getStatus()).isEqualTo(TaskInstanceStatus.COMPLETED);
        assertThat(vo.getRevision()).isEqualTo(4L);
        assertThat(vo.getSubmissionCount()).isEqualTo(2L);
        assertThat(vo.getAssignee()).isEqualTo(new OpenTaskDetailVO.TaskAssigneeVO(11L, "译者A"));
        assertThat(vo.getSubmission().getState()).isEqualTo("submitted");
        assertThat(vo.getSubmission().getSubmittedAt()).isEqualTo(submittedAt);
        assertThat(vo.getSubmission().getValues()).containsExactly(
                new OpenTaskDetailVO.TaskFieldValueVO("note", "备注", "text", "已完成", null),
                new OpenTaskDetailVO.TaskFieldValueVO("doc", "译稿", "file", null,
                        new OpenTaskDetailVO.TaskFileValueVO("900", "译稿.docx", "12KB")),
                new OpenTaskDetailVO.TaskFieldValueVO("opt", "附表", "file", null, null));
    }

    @Test
    void shouldHandleNullAssigneeNullFieldsAndUnparseableUserIds() {
        TaskInstance instance = TaskInstance.builder()
                .id(101L).itemId(20L).projectId(30L)
                .status(TaskInstanceStatus.PENDING).revision(0L).build();
        when(taskInstanceReadSupport.loadTaskMetadata(101L)).thenReturn(
                new TaskInstanceReadSupport.TaskMetadata(
                        instance, "第1话", "企划A", new SlotLabels.Position(1, 1, null), 0L));

        TaskInstanceDetailResultBO detail = new TaskInstanceDetailResultBO();
        detail.setTask(new TaskInstanceDetailResultBO.TaskSummaryResultBO("101", "校对", 1, "0", null));
        detail.setSubmission(new TaskInstanceDetailResultBO.TaskSubmissionResultBO("not_submitted", null, null));
        when(taskInstanceService.getTaskInstanceDetail(any(TaskInstanceDetailParamsBO.class))).thenReturn(detail);

        OpenTaskDetailVO vo = openTaskQueryService.getTaskDetail(101L, 22L);
        assertThat(vo.getAssignee()).isNull();
        assertThat(vo.getSubmission().getValues()).isEmpty();

        LocalDateTime submittedAt = LocalDateTime.of(2026, 3, 2, 10, 0, 0);
        when(taskInstanceService.listSubmissionVersions(any(TaskSubmissionVersionsParamsBO.class))).thenReturn(List.of(
                TaskSubmissionVersionResultBO.builder().versionNo(3).status("REJECTED").submittedAt(submittedAt)
                        .submitter(new TaskSubmissionVersionResultBO.TaskParticipantResultBO("11", "译者A", null))
                        .reviewer(new TaskSubmissionVersionResultBO.TaskParticipantResultBO("12", "审核B", null))
                        .reviewComment("漏页").handoverNote("注意第3页")
                        .fields(List.of(new TaskInstanceDetailResultBO.TaskTextFieldResultBO("k", "L", "text", "v")))
                        .build(),
                TaskSubmissionVersionResultBO.builder().versionNo(2).submitter(null).fields(null).build(),
                TaskSubmissionVersionResultBO.builder().versionNo(1)
                        .submitter(new TaskSubmissionVersionResultBO.TaskParticipantResultBO(" ", "空白", null)).build(),
                TaskSubmissionVersionResultBO.builder().versionNo(0)
                        .submitter(new TaskSubmissionVersionResultBO.TaskParticipantResultBO("not-num", "异常", null)).build(),
                TaskSubmissionVersionResultBO.builder().versionNo(-1)
                        .submitter(new TaskSubmissionVersionResultBO.TaskParticipantResultBO(null, "空ID", null)).build()));

        List<OpenSubmissionVersionVO> versions = openTaskQueryService.listSubmissions(101L, 22L);

        assertThat(versions).hasSize(5);
        assertThat(versions.get(0).getVersionNo()).isEqualTo(3);
        assertThat(versions.get(0).getSubmitter()).isEqualTo(new OpenSubmissionVersionVO.SubmitterVO(11L, "译者A"));
        assertThat(versions.get(0).getValues()).hasSize(1);
        assertThat(versions.get(1).getSubmitter()).isNull();
        assertThat(versions.get(1).getValues()).isEmpty();
        assertThat(versions.get(2).getSubmitter()).isEqualTo(new OpenSubmissionVersionVO.SubmitterVO(null, "空白"));
        assertThat(versions.get(3).getSubmitter()).isEqualTo(new OpenSubmissionVersionVO.SubmitterVO(null, "异常"));
        assertThat(versions.get(4).getSubmitter()).isEqualTo(new OpenSubmissionVersionVO.SubmitterVO(null, "空ID"));
    }

    @Test
    void shouldDelegateThroughOpenTaskReadController() {
        OpenTaskReadController controller = new OpenTaskReadController(taskInstanceService, openTaskQueryService);
        OpenApiPrincipal principal = new OpenApiPrincipal(1L, 11L, 22L);

        TaskInstance instance = TaskInstance.builder()
                .id(100L).itemId(20L).projectId(30L)
                .status(TaskInstanceStatus.PENDING).revision(1L).build();
        when(taskInstanceReadSupport.loadTaskMetadata(100L)).thenReturn(
                new TaskInstanceReadSupport.TaskMetadata(
                        instance, "第1话", "企划A", new SlotLabels.Position(1, 1, null), 0L));
        TaskInstanceDetailResultBO detail = new TaskInstanceDetailResultBO();
        detail.setTask(new TaskInstanceDetailResultBO.TaskSummaryResultBO("100", "翻译", 1, "1", null));
        detail.setSubmission(new TaskInstanceDetailResultBO.TaskSubmissionResultBO("not_submitted", null, null));
        when(taskInstanceService.getTaskInstanceDetail(any(TaskInstanceDetailParamsBO.class))).thenReturn(detail);
        when(taskInstanceService.listSubmissionVersions(any(TaskSubmissionVersionsParamsBO.class)))
                .thenReturn(List.of());
        when(taskInstanceService.getTaskAttachmentDownload(any())).thenReturn(
                ProjectAttachmentDownloadResultBO.builder().readUrl("https://file").expireAt(1800000L).build());

        assertThat(controller.getTaskDetail(principal, 100L).getTaskInstanceId()).isEqualTo(100L);
        assertThat(controller.listSubmissions(principal, 100L)).isEmpty();
        assertThat(controller.getTaskAttachmentReadUrl(principal, 100L, 900L))
                .isEqualTo(new OpenReadUrlVO("https://file", 1800000L));
    }
}
