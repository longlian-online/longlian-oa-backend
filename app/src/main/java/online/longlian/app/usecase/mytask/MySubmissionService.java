package online.longlian.app.usecase.mytask;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskSubmissionMapper;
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
import online.longlian.app.pojo.bo.workflow.task.TaskSubmissionVersionResultBO;
import online.longlian.app.service.user.UserSummaryResolver;
import online.longlian.app.service.workflow.task.TaskAttachmentPresenter;
import online.longlian.app.service.workflow.task.TaskInstanceAssembler;
import online.longlian.app.service.workflow.task.form.TaskFormService;
import online.longlian.app.service.workflow.task.stage.SlotLabels;
import online.longlian.common.enumeration.TaskSubmissionStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 我的历史提交：按提交时间分页返回当前用户在当前组织提交过的任务版本，
 * 复用槽位编号、表单解析、附件呈现与用户摘要解析。
 */
@Service
@RequiredArgsConstructor
public class MySubmissionService {

    private final TaskSubmissionMapper taskSubmissionMapper;
    private final TaskInstanceMapper taskInstanceMapper;
    private final TaskFormService taskFormService;
    private final TaskAttachmentPresenter taskAttachmentPresenter;
    private final TaskInstanceAssembler taskInstanceAssembler;
    private final UserSummaryResolver userSummaryResolver;

    public PageResultBO<MySubmissionResultBO> listMySubmissions(MySubmissionParamsBO params) {
        boolean desc = params.getSortDirection() != SortDirection.ASC;
        MySubmissionSearchParamsBO searchParams = MySubmissionSearchParamsBO.builder()
                .userId(params.getUserId())
                .orgId(params.getOrgId())
                .statusCode(params.getStatus() == null ? null : params.getStatus().getCode())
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
        List<MySubmissionRowBO> rows = taskSubmissionMapper.selectMySubmissions(searchParams, offset, pageSize);
        if (rows.isEmpty()) {
            return new PageResultBO<>(Collections.emptyList(), total);
        }

        List<Long> itemIds = rows.stream().map(MySubmissionRowBO::getItemId).distinct().toList();
        Map<Long, List<ItemStageNodeStatusBO>> nodesByItem = taskInstanceMapper.selectItemStageNodeStatuses(itemIds)
                .stream().collect(Collectors.groupingBy(ItemStageNodeStatusBO::getItemId));

        List<Long> reviewerIds = rows.stream()
                .filter(row -> row.getStatus() == TaskSubmissionStatus.REJECTED)
                .map(MySubmissionRowBO::getReviewerId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, UserSummaryBO> reviewerMap = reviewerIds.isEmpty()
                ? Collections.emptyMap()
                : userSummaryResolver.resolveByIds(reviewerIds);

        List<MySubmissionResultBO> results = rows.stream()
                .map(row -> toResultBO(
                        row,
                        params.getOrgId(),
                        nodesByItem.getOrDefault(row.getItemId(), Collections.emptyList()),
                        reviewerMap))
                .toList();

        return new PageResultBO<>(results, total);
    }

    private MySubmissionResultBO toResultBO(
            MySubmissionRowBO row,
            Long orgId,
            List<ItemStageNodeStatusBO> itemNodes,
            Map<Long, UserSummaryBO> reviewerMap) {
        SlotLabels.Position slot = SlotLabels.of(row.getNodeId(), itemNodes);
        MySubmissionResultBO.MySubmissionResultBOBuilder builder = MySubmissionResultBO.builder()
                .submissionId(row.getSubmissionId())
                .instanceId(row.getInstanceId())
                .itemId(row.getItemId())
                .projectId(row.getProjectId())
                .projectName(row.getProjectName())
                .itemTitle(row.getItemTitle())
                .nodeName(row.getNodeName())
                .stageSort(row.getStageSort())
                .slotIndex(slot.slotIndex())
                .slotTotal(slot.slotTotal())
                .serialStep(slot.serialStep())
                .versionNo(row.getVersionNo())
                .status(row.getStatus().name())
                .submittedAt(row.getSubmittedAt());

        if (row.getStatus() == TaskSubmissionStatus.REJECTED) {
            builder.reviewedAt(row.getReviewedAt())
                    .reviewer(toParticipant(row.getReviewerId(), reviewerMap))
                    .reviewComment(row.getReviewComment());
        }

        try {
            List<TaskFormFieldBO> fields = taskFormService.parseFields(row.getMetaSchema());
            TaskFormValuesResultBO validated = taskFormService.parseValues(fields, row.getMetadata());
            Map<Long, TaskAttachmentResultBO> attachments = taskAttachmentPresenter.present(
                    row.getInstanceId(), orgId, validated.resourceIds());
            builder.fields(taskInstanceAssembler.displayFields(fields, validated, attachments))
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
