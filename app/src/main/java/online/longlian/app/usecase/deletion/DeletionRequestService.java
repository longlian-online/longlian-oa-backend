package online.longlian.app.usecase.deletion;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.infra.event.DomainEvent;
import online.longlian.app.infra.event.DomainEventBus;
import online.longlian.app.infra.event.DomainEventPayloads;
import online.longlian.app.infra.webhook.WebhookEventCatalog;
import online.longlian.app.mapper.DeletionRequestMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.service.user.UserSummaryResolver;
import online.longlian.app.pojo.bo.deletion.DeletionRequestInfoBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.entity.DeletionRequest;
import online.longlian.app.service.workflow.item.ItemService;
import online.longlian.app.service.project.ProjectService;
import online.longlian.app.service.user.UserService;
import online.longlian.app.usecase.notification.AdminReviewNotificationPublisher;
import online.longlian.common.enumeration.DeletionRequestStatus;
import online.longlian.common.enumeration.InboxNotificationKind;
import online.longlian.common.enumeration.DeletionTargetType;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class DeletionRequestService {

    private final DeletionRequestMapper deletionRequestMapper;
    private final ProjectService projectService;
    private final ItemService itemService;
    private final UserService userService;
    private final Clock clock;
    private final AdminReviewNotificationPublisher adminReviewNotificationPublisher;
    private final DomainEventBus domainEventBus;
    private final ProjectMapper projectMapper;
    private final UserSummaryResolver userSummaryResolver;

    @Transactional(rollbackFor = Exception.class)
    public void createProjectRequest(Long projectId, Long userId, Long orgId, String reason) {
        createProjectRequest(projectId, userId, orgId, reason, true);
    }

    @Transactional(rollbackFor = Exception.class)
    public void createProjectRequest(Long projectId, Long userId, Long orgId, String reason,
                                     boolean allowAdminOverride) {
        String title = allowAdminOverride
                ? projectService.requireCreatorProjectTitle(projectId, userId, orgId)
                : projectService.requireCreatorProjectTitle(projectId, userId, orgId, false);
        if (!itemService.hasProjectItems(projectId)) {
            throw new AppException(ResultCode.PARAM_ERROR, "企划没有项目，可直接删除");
        }
        insert(DeletionTargetType.PROJECT, projectId, projectId, title, userId, orgId, reason);
    }

    @Transactional(rollbackFor = Exception.class)
    public void createItemRequest(Long projectId, Long itemId, Long userId, Long orgId, String reason) {
        createItemRequest(projectId, itemId, userId, orgId, reason, true);
    }

    @Transactional(rollbackFor = Exception.class)
    public void createItemRequest(Long projectId, Long itemId, Long userId, Long orgId, String reason,
                                  boolean allowAdminOverride) {
        if (allowAdminOverride) {
            projectService.requireCreatorProjectTitle(projectId, userId, orgId);
        } else {
            projectService.requireCreatorProjectTitle(projectId, userId, orgId, false);
        }
        String title = itemService.requireItemTitle(projectId, itemId);
        if (!itemService.hasSubmissionRecord(itemId)) {
            throw new AppException(ResultCode.PARAM_ERROR, "项目没有提交记录，不能提交删除申请");
        }
        insert(DeletionTargetType.ITEM, itemId, projectId, title, userId, orgId, reason);
    }

    public PageResultBO<DeletionRequestInfoBO> listPending(Long orgId, int pageNum, int pageSize) {
        Page<DeletionRequest> page = deletionRequestMapper.selectPage(new Page<>(pageNum, pageSize),
                new LambdaQueryWrapper<DeletionRequest>()
                        .eq(DeletionRequest::getOrgId, orgId)
                        .eq(DeletionRequest::getStatus, DeletionRequestStatus.PENDING)
                        .orderByDesc(DeletionRequest::getCreatedAt)
                        .orderByDesc(DeletionRequest::getId));
        List<DeletionRequest> requests = page.getRecords();
        if (requests.isEmpty()) {
            return new PageResultBO<>(Collections.emptyList(), page.getTotal());
        }
        Map<Long, String> requesterNames = userService.displayNames(
                requests.stream().map(DeletionRequest::getRequesterId).distinct().toList());
        List<DeletionRequestInfoBO> list = requests.stream()
                .map(request -> DeletionRequestInfoBO.builder()
                        .id(request.getId())
                        .targetType(request.getTargetType())
                        .targetId(request.getTargetId())
                        .projectId(request.getProjectId())
                        .title(request.getTargetTitle())
                        .reason(request.getReason())
                        .requesterName(requesterNames.get(request.getRequesterId()))
                        .createdAt(request.getCreatedAt())
                        .build())
                .toList();
        return new PageResultBO<>(list, page.getTotal());
    }

    @Transactional(rollbackFor = Exception.class)
    public void review(Long requestId, Long orgId, Long reviewerId, DeletionRequestStatus status) {
        if (status != DeletionRequestStatus.APPROVED && status != DeletionRequestStatus.REJECTED) {
            throw new AppException(ResultCode.PARAM_ERROR, "审核结果只能为通过或拒绝");
        }
        DeletionRequest request = deletionRequestMapper.selectById(requestId);
        if (request == null || !orgId.equals(request.getOrgId())) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "删除申请不存在");
        }
        if (request.getStatus() != DeletionRequestStatus.PENDING) {
            throw new AppException(ResultCode.OPERATION_FAIL, "该申请已审核");
        }
        if (status == DeletionRequestStatus.APPROVED) {
            apply(request, orgId);
        }
        LocalDateTime now = LocalDateTime.now(clock);
        int updated = deletionRequestMapper.update(null, new LambdaUpdateWrapper<DeletionRequest>()
                .eq(DeletionRequest::getId, requestId)
                .eq(DeletionRequest::getStatus, DeletionRequestStatus.PENDING)
                .set(DeletionRequest::getStatus, status)
                .set(DeletionRequest::getReviewerId, reviewerId)
                .set(DeletionRequest::getReviewedAt, now)
                .set(DeletionRequest::getUpdatedAt, now));
        if (updated != 1) {
            throw new AppException(ResultCode.OPERATION_FAIL, "该申请已审核");
        }
    }

    private void apply(DeletionRequest request, Long orgId) {
        if (request.getTargetType() == DeletionTargetType.PROJECT) {
            itemService.deleteProjectItemsForReview(request.getTargetId(), orgId);
            projectService.deleteProjectForReview(request.getTargetId(), orgId);
            return;
        }
        itemService.deleteProjectItemForReview(request.getProjectId(), request.getTargetId(), orgId);
    }

    private void insert(DeletionTargetType targetType, Long targetId, Long projectId, String title,
                        Long userId, Long orgId, String reason) {
        LocalDateTime now = LocalDateTime.now(clock);
        DeletionRequest request = DeletionRequest.builder()
                .orgId(orgId)
                .targetType(targetType)
                .targetId(targetId)
                .projectId(projectId)
                .targetTitle(title == null ? "" : title)
                .reason(reason.trim())
                .requesterId(userId)
                .status(DeletionRequestStatus.PENDING)
                .createdAt(now)
                .updatedAt(now)
                .build();
        try {
            deletionRequestMapper.insert(request);
        } catch (DuplicateKeyException exception) {
            throw new AppException(ResultCode.OPERATION_FAIL, "已提交删除申请，请等待审核");
        }
        adminReviewNotificationPublisher.publish(orgId, InboxNotificationKind.DELETION_REQUEST,
                request.getId(), request.getCreatedAt(), userId);
        publishDeletionRequestedEvent(request, title);
    }

    private void publishDeletionRequestedEvent(DeletionRequest request, String fallbackProjectTitle) {
        Project project = projectMapper.selectById(request.getProjectId());
        UserSummaryBO requester = userSummaryResolver.resolveByIds(List.of(request.getRequesterId())).get(request.getRequesterId());
        String requesterNickname = requester != null ? DomainEventPayloads.normalizeNickname(requester.nickname()) : null;
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("requestId", Long.toString(request.getId()));
        payload.put("targetType", request.getTargetType() == DeletionTargetType.PROJECT ? "project" : "item");
        payload.put("targetId", Long.toString(request.getTargetId()));
        payload.put("project", project != null
                ? DomainEventPayloads.projectRef(project.getId(), project.getTitle(), project.getCoverFileId())
                : DomainEventPayloads.projectRef(request.getProjectId(), fallbackProjectTitle, null));
        payload.put("targetTitle", request.getTargetTitle());
        payload.put("reason", request.getReason());
        payload.put("requester", DomainEventPayloads.userRef(request.getRequesterId(), requesterNickname));
        domainEventBus.publish(DomainEvent.builder()
                .orgId(request.getOrgId())
                .eventType(WebhookEventCatalog.DELETION_REQUESTED)
                .actorId(request.getRequesterId())
                .actorNickname(requesterNickname)
                .resourceType("deletion_request")
                .resourceId(request.getId())
                .payload(payload)
                .occurredAt(request.getCreatedAt())
                .build());
    }
}
