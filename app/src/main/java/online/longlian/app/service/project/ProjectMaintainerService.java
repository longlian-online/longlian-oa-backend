package online.longlian.app.service.project;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.infra.storage.ImageResizePreset;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.mapper.ProjectMaintainerMapper;
import online.longlian.app.pojo.bo.notification.NotificationBatchCreateParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationCreateBO;
import online.longlian.app.pojo.bo.common.OrganizationMemberDetailsResultBO;
import online.longlian.app.pojo.bo.project.ProjectMaintainerItemBO;
import online.longlian.app.pojo.bo.project.ProjectMaintainerListResultBO;
import online.longlian.app.pojo.bo.project.ProjectMaintainerMutationParamsBO;
import online.longlian.app.pojo.bo.project.workshop.ProjectWorkshopAddParamsBO;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.ProjectMaintainer;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.usecase.notification.InboxNotificationService;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProjectMaintainerService {

    public static final int MAX_MAINTAINERS = 10;

    private final ProjectMaintainerMapper projectMaintainerMapper;
    private final PlanningAccessPolicy planningAccessPolicy;
    private final OrganizationMembershipService organizationMembershipService;
    private final ProjectProgressHandler projectProgressHandler;
    private final ResourceService resourceService;
    private final InboxNotificationService inboxNotificationService;
    private final Clock clock;

    public ProjectMaintainerListResultBO listMaintainers(Long projectId, Long orgId) {
        planningAccessPolicy.requireVisibleProject(projectId, orgId);
        List<ProjectMaintainer> rows = projectMaintainerMapper.listByProjectId(projectId);
        if (rows.isEmpty()) {
            return new ProjectMaintainerListResultBO(List.of(), MAX_MAINTAINERS);
        }
        Map<Long, ProjectMaintainer> rowByUser = new LinkedHashMap<>();
        for (ProjectMaintainer row : rows) {
            rowByUser.putIfAbsent(row.getUserId(), row);
        }
        List<OrganizationMemberDetailsResultBO> activeMembers = organizationMembershipService
                .listMemberProfiles(orgId, List.copyOf(rowByUser.keySet()));
        List<Long> avatarIds = activeMembers.stream()
                .map(OrganizationMemberDetailsResultBO::avatarFileId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        Map<Long, String> avatars = ImageResizePreset.AVATAR.apply(resourceService.getResourceReadUrls(avatarIds));
        List<ProjectMaintainerItemBO> items = activeMembers.stream()
                .map(member -> {
                    ProjectMaintainer row = rowByUser.get(member.userId());
                    String avatarUrl = member.avatarFileId() == null ? null : avatars.get(member.avatarFileId());
                    return new ProjectMaintainerItemBO(
                            member.userId(),
                            member.nickname(),
                            avatarUrl,
                            row == null ? null : row.getCreatedAt());
                })
                .toList();
        return new ProjectMaintainerListResultBO(items, MAX_MAINTAINERS);
    }

    public List<Long> listActiveMaintainerIds(Long projectId, Long orgId) {
        List<ProjectMaintainer> rows = projectMaintainerMapper.listByProjectId(projectId);
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> userIds = rows.stream().map(ProjectMaintainer::getUserId).distinct().toList();
        return organizationMembershipService.listMemberProfiles(orgId, userIds).stream()
                .map(OrganizationMemberDetailsResultBO::userId)
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public void addMaintainer(ProjectMaintainerMutationParamsBO params) {
        String deniedMessage = params.isAllowAdminOverride()
                ? "仅企划负责人或具备企划代管权限的成员可管理企划维护者"
                : "仅企划负责人可管理企划维护者";
        Project project = planningAccessPolicy.lockAdministeredProject(
                params.getProjectId(), params.getOperatorId(), params.getOrgId(),
                params.isAllowAdminOverride(), deniedMessage);
        if (Objects.equals(project.getLeaderId(), params.getTargetUserId())) {
            throw new AppException(ResultCode.PARAM_ERROR, "企划负责人无需重复设为维护者");
        }
        organizationMembershipService.requireAssignableMember(params.getTargetUserId(), params.getOrgId());

        List<ProjectMaintainer> existing = projectMaintainerMapper.listByProjectId(project.getId());
        if (existing.stream().anyMatch(row -> Objects.equals(row.getUserId(), params.getTargetUserId()))) {
            throw new AppException(ResultCode.PARAM_ERROR, "该成员已是企划维护者");
        }
        // 清理已离组或已停用的残留维护者记录，避免占用 10 人名额上限。
        Set<Long> activeIds = organizationMembershipService.listMemberProfiles(
                        params.getOrgId(), existing.stream().map(ProjectMaintainer::getUserId).distinct().toList())
                .stream()
                .map(OrganizationMemberDetailsResultBO::userId)
                .collect(Collectors.toSet());
        List<Long> staleUserIds = existing.stream()
                .map(ProjectMaintainer::getUserId)
                .filter(uid -> !activeIds.contains(uid))
                .distinct()
                .toList();
        if (!staleUserIds.isEmpty()) {
            projectMaintainerMapper.deleteByProjectIdAndUserIds(project.getId(), staleUserIds);
        }
        if (activeIds.size() >= MAX_MAINTAINERS) {
            throw new AppException(ResultCode.PARAM_ERROR, "每个企划最多设置 " + MAX_MAINTAINERS + " 名维护者");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        projectMaintainerMapper.insert(ProjectMaintainer.builder()
                .orgId(params.getOrgId())
                .projectId(project.getId())
                .userId(params.getTargetUserId())
                .grantedBy(params.getOperatorId())
                .createdAt(now)
                .build());
        projectProgressHandler.addToWorkshop(ProjectWorkshopAddParamsBO.builder()
                .projectId(project.getId())
                .userId(params.getTargetUserId())
                .orgId(params.getOrgId())
                .build());
        if (!Objects.equals(params.getOperatorId(), params.getTargetUserId())) {
            inboxNotificationService.createBatch(new NotificationBatchCreateParamsBO(
                    params.getOrgId(),
                    params.getOperatorId(),
                    List.of(new NotificationCreateBO(
                            params.getTargetUserId(),
                            InboxNotificationKind.PROJECT_MAINTAINER_GRANTED,
                            project.getId(),
                            IdWorker.getId(),
                            now))));
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void removeMaintainer(ProjectMaintainerMutationParamsBO params) {
        String deniedMessage = params.isAllowAdminOverride()
                ? "仅企划负责人或具备企划代管权限的成员可管理企划维护者"
                : "仅企划负责人可管理企划维护者";
        Project project = planningAccessPolicy.lockAdministeredProject(
                params.getProjectId(), params.getOperatorId(), params.getOrgId(),
                params.isAllowAdminOverride(), deniedMessage);
        int deleted = projectMaintainerMapper.deleteByProjectIdAndUserId(project.getId(), params.getTargetUserId());
        if (deleted > 0 && !Objects.equals(params.getOperatorId(), params.getTargetUserId())) {
            inboxNotificationService.createBatch(new NotificationBatchCreateParamsBO(
                    params.getOrgId(),
                    params.getOperatorId(),
                    List.of(new NotificationCreateBO(
                            params.getTargetUserId(),
                            InboxNotificationKind.PROJECT_MAINTAINER_REVOKED,
                            project.getId(),
                            IdWorker.getId(),
                            LocalDateTime.now(clock)))));
        }
    }
}
