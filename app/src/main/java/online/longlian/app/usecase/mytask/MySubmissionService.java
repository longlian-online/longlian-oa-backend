package online.longlian.app.usecase.mytask;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.common.TaskFormFieldBO;
import online.longlian.app.pojo.bo.common.TaskFormValuesResultBO;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.bo.workflow.mytask.MySubmissionParamsBO;
import online.longlian.app.pojo.bo.workflow.mytask.MySubmissionResultBO;
import online.longlian.app.pojo.bo.workflow.mytask.MySubmissionRowBO;
import online.longlian.app.pojo.bo.workflow.mytask.MySubmissionSearchParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskAttachmentResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskSubmissionVersionResultBO;
import online.longlian.app.pojo.entity.TaskSubmission;
import online.longlian.app.service.user.UserSummaryResolver;
import online.longlian.app.service.workflow.task.TaskAttachmentPresenter;
import online.longlian.app.service.workflow.task.TaskInstanceAssembler;
import online.longlian.app.service.workflow.task.form.TaskFormService;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 我的历史任务：按任务实例分页聚合当前用户在当前组织提交过的任务，
 * 列表按该任务最近一次提交时间排序，展开后按版本号倒序展示每次提交记录。
 */
@Service
@RequiredArgsConstructor
public class MySubmissionService {

    private final TaskSubmissionMapper taskSubmissionMapper;
    private final TaskFormService taskFormService;
    private final TaskAttachmentPresenter taskAttachmentPresenter;
    private final TaskInstanceAssembler taskInstanceAssembler;
    private final UserSummaryResolver userSummaryResolver;

    public PageResultBO<MySubmissionResultBO> listMySubmissions(MySubmissionParamsBO params) {
        boolean desc = params.getSortDirection() != SortDirection.ASC;
        MySubmissionSearchParamsBO searchParams = MySubmissionSearchParamsBO.builder()
                .userId(params.getUserId())
                .orgId(params.getOrgId())
                .matchPattern(buildMatchPattern(params.getKeyword()))
                .desc(desc)
                .build();

        long total = taskSubmissionMapper.selectMySubmissionCount(searchParams);
        if (total == 0) {
            return new PageResultBO<>(Collections.emptyList(), 0L);
        }

        int pageNum = params.getPage().getPageNum();
        int pageSize = params.getPage().getPageSize();
        int offset = (pageNum - 1) * pageSize;
        List<MySubmissionRowBO> taskRows = taskSubmissionMapper.selectMySubmissions(searchParams, offset, pageSize);
        if (taskRows.isEmpty()) {
            return new PageResultBO<>(Collections.emptyList(), total);
        }

        List<Long> instanceIds = taskRows.stream().map(MySubmissionRowBO::getInstanceId).toList();
        List<TaskSubmission> allSubmissions = taskSubmissionMapper.selectMySubmissionsByInstanceIds(
                params.getUserId(), instanceIds);
        Map<Long, List<TaskSubmission>> submissionsByInstance = allSubmissions.stream()
                .collect(Collectors.groupingBy(TaskSubmission::getTaskInstanceId));

        List<Long> reviewerIds = allSubmissions.stream()
                .filter(submission -> StringUtils.hasText(submission.getReviewComment()))
                .map(TaskSubmission::getReviewerId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, UserSummaryBO> reviewerMap = reviewerIds.isEmpty()
                ? Collections.emptyMap()
                : userSummaryResolver.resolveByIds(reviewerIds);

        List<MySubmissionResultBO> results = taskRows.stream()
                .map(row -> toResultBO(
                        row,
                        params.getOrgId(),
                        submissionsByInstance.getOrDefault(row.getInstanceId(), Collections.emptyList()),
                        reviewerMap))
                .toList();

        return new PageResultBO<>(results, total);
    }

    private MySubmissionResultBO toResultBO(
            MySubmissionRowBO row,
            Long orgId,
            List<TaskSubmission> submissions,
            Map<Long, UserSummaryBO> reviewerMap) {
        Optional<List<TaskFormFieldBO>> formFields = parseFormFields(row.getMetaSchema());
        List<MySubmissionResultBO.SubmissionEntryResultBO> entries = submissions.stream()
                .map(submission -> toSubmissionEntry(row.getInstanceId(), orgId, formFields, submission, reviewerMap))
                .toList();

        return MySubmissionResultBO.builder()
                .instanceId(row.getInstanceId())
                .itemId(row.getItemId())
                .projectId(row.getProjectId())
                .projectName(row.getProjectName())
                .itemTitle(row.getItemTitle())
                .nodeName(row.getNodeName())
                .latestSubmittedAt(row.getLatestSubmittedAt())
                .submissionCount(entries.size())
                .submissions(entries)
                .build();
    }

    private Optional<List<TaskFormFieldBO>> parseFormFields(String metaSchema) {
        try {
            return Optional.of(taskFormService.parseFields(metaSchema));
        } catch (AppException exception) {
            return Optional.empty();
        }
    }

    private MySubmissionResultBO.SubmissionEntryResultBO toSubmissionEntry(
            Long instanceId,
            Long orgId,
            Optional<List<TaskFormFieldBO>> formFields,
            TaskSubmission submission,
            Map<Long, UserSummaryBO> reviewerMap) {
        MySubmissionResultBO.SubmissionEntryResultBO.SubmissionEntryResultBOBuilder builder =
                MySubmissionResultBO.SubmissionEntryResultBO.builder()
                        .submissionId(submission.getId())
                        .versionNo(submission.getVersionNo())
                        .submittedAt(submission.getCreatedAt());

        if (StringUtils.hasText(submission.getReviewComment())) {
            builder.reviewedAt(submission.getReviewedAt())
                    .reviewer(toParticipant(submission.getReviewerId(), reviewerMap))
                    .reviewComment(submission.getReviewComment());
        }

        if (formFields.isEmpty()) {
            return builder.fields(Collections.emptyList()).unreadable(true).build();
        }

        try {
            List<TaskFormFieldBO> parsedFields = formFields.get();
            TaskFormValuesResultBO validated = taskFormService.parseValues(parsedFields, submission.getMetadata());
            Map<Long, TaskAttachmentResultBO> attachments = taskAttachmentPresenter.present(
                    instanceId, orgId, validated.resourceIds());
            builder.fields(taskInstanceAssembler.displayFields(parsedFields, validated, attachments))
                    .unreadable(false);
        } catch (AppException exception) {
            builder.fields(Collections.emptyList())
                    .unreadable(true);
        }

        return builder.build();
    }

    private TaskSubmissionVersionResultBO.TaskParticipantResultBO toParticipant(
            Long userId, Map<Long, UserSummaryBO> userMap) {
        if (userId == null) {
            return null;
        }
        UserSummaryBO user = userMap.get(userId);
        return new TaskSubmissionVersionResultBO.TaskParticipantResultBO(
                userId.toString(),
                user == null ? null : user.nickname(),
                user == null ? null : user.avatarUrl());
    }

    private String buildMatchPattern(String keyword) {
        if (!StringUtils.hasText(keyword)) {
            return null;
        }
        return "%" + keyword.trim()
                .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }
}
