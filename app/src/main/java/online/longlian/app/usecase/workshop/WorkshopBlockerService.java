package online.longlian.app.usecase.workshop;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.enumeration.WorkshopBlockerScope;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.infra.storage.ImageResizePreset;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.pojo.bo.common.ResourceReadUrlGetResultBO;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.TaskInstanceLatestRejectionBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerListParamsBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerNodeRowBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerPageResultBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerSummaryBO;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.service.user.UserSummaryResolver;
import online.longlian.common.enumeration.TaskInstanceStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class WorkshopBlockerService {

    private final TaskInstanceMapper taskInstanceMapper;
    private final OrganizationMembershipService organizationMembershipService;
    private final WorkshopProjectHandler workshopProjectHandler;
    private final UserSummaryResolver userSummaryResolver;
    private final ResourceService resourceService;
    private final WorkshopBlockerAssembler workshopBlockerAssembler;
    private final Clock clock;

    public WorkshopBlockerPageResultBO getWorkshopBlockers(WorkshopBlockerListParamsBO params) {
        boolean canViewOrg = organizationMembershipService.isEnabledAdministrator(
                params.getUserId(), params.getOrgId());
        WorkshopBlockerScope scope = params.getScope() == null ? WorkshopBlockerScope.MINE : params.getScope();
        if (scope == WorkshopBlockerScope.ORG && !canViewOrg) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "仅组织所有者或管理员可查看全组织阻塞");
        }

        Long typeId = workshopProjectHandler.resolveTypeId(params.getOrgId(), params.getProjectType());
        Long leaderId = scope == WorkshopBlockerScope.MINE ? params.getUserId() : null;

        List<WorkshopBlockerNodeRowBO> rows = taskInstanceMapper.selectWorkshopBlockerNodeRows(
                params.getOrgId(), leaderId, typeId);
        if (rows == null || rows.isEmpty()) {
            return new WorkshopBlockerPageResultBO(
                    canViewOrg, new WorkshopBlockerSummaryBO(0, 0, 0, 0), 0L, List.of());
        }

        Map<Long, LocalDateTime> latestRejectedAtByInstance = loadLatestRejections(rows);
        Set<Long> userIds = collectUserIds(rows);
        Map<Long, UserSummaryBO> userSummaries = userIds.isEmpty()
                ? Collections.emptyMap()
                : userSummaryResolver.resolveByIds(userIds);
        Map<Long, String> thumbnailUrls = resolveThumbnailUrls(rows);

        return workshopBlockerAssembler.assemble(
                rows,
                latestRejectedAtByInstance,
                userSummaries,
                thumbnailUrls,
                params,
                canViewOrg,
                LocalDateTime.now(clock));
    }

    private Map<Long, LocalDateTime> loadLatestRejections(List<WorkshopBlockerNodeRowBO> rows) {
        List<Long> incompleteInstanceIds = rows.stream()
                .filter(row -> row.getStatus() != TaskInstanceStatus.COMPLETED)
                .map(WorkshopBlockerNodeRowBO::getInstanceId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (incompleteInstanceIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return taskInstanceMapper.selectLatestRejectedAtByInstanceIds(incompleteInstanceIds).stream()
                .filter(row -> row.getTaskInstanceId() != null && row.getLatestRejectedAt() != null)
                .collect(Collectors.toMap(
                        TaskInstanceLatestRejectionBO::getTaskInstanceId,
                        TaskInstanceLatestRejectionBO::getLatestRejectedAt,
                        (a, b) -> a.isAfter(b) ? a : b));
    }

    private Set<Long> collectUserIds(List<WorkshopBlockerNodeRowBO> rows) {
        Set<Long> userIds = new HashSet<>();
        for (WorkshopBlockerNodeRowBO row : rows) {
            if (row.getLeaderId() != null && row.getLeaderId() > 0) {
                userIds.add(row.getLeaderId());
            }
            if (row.getStatus() == TaskInstanceStatus.CLAIMED
                    && row.getAssigneeId() != null
                    && row.getAssigneeId() > 0) {
                userIds.add(row.getAssigneeId());
            }
        }
        return userIds;
    }

    private Map<Long, String> resolveThumbnailUrls(List<WorkshopBlockerNodeRowBO> rows) {
        Map<Long, Long> preferredFileIdByProject = new HashMap<>();
        for (WorkshopBlockerNodeRowBO row : rows) {
            if (preferredFileIdByProject.containsKey(row.getProjectId())) {
                continue;
            }
            Long fileId = selectPreferredImageId(row);
            if (fileId != null) {
                preferredFileIdByProject.put(row.getProjectId(), fileId);
            }
        }
        if (preferredFileIdByProject.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> fileIds = preferredFileIdByProject.values().stream().distinct().toList();
        Map<Long, ResourceReadUrlGetResultBO> urlMap = resourceService.getResourceReadUrls(fileIds);
        Map<Long, String> result = new HashMap<>();
        for (Map.Entry<Long, Long> entry : preferredFileIdByProject.entrySet()) {
            ResourceReadUrlGetResultBO readUrl = urlMap.get(entry.getValue());
            if (readUrl != null && readUrl.getUrl() != null) {
                result.put(entry.getKey(), ImageResizePreset.THUMBNAIL.apply(readUrl.getUrl()));
            }
        }
        return result;
    }

    private static Long selectPreferredImageId(WorkshopBlockerNodeRowBO row) {
        if (row.getThumbnailFileId() != null && row.getThumbnailFileId() > 0) {
            return row.getThumbnailFileId();
        }
        if (row.getCoverFileId() != null && row.getCoverFileId() > 0) {
            return row.getCoverFileId();
        }
        return null;
    }
}
