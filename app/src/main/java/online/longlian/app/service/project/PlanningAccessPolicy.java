package online.longlian.app.service.project;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.enumeration.OrgPermission;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.service.rbac.OrgRbacService;
import online.longlian.common.enumeration.Status;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/**
 * 企划可见性与管理权统一判定组件。
 * 管理权定义为：企划负责人，或本组织启用中且具备企划代管权限（org:planning-override）的成员（含组织所有者）。
 */
@Component
@RequiredArgsConstructor
public class PlanningAccessPolicy {

    private final ProjectMapper projectMapper;
    private final OrgRbacService orgRbacService;

    public boolean isManager(Long leaderId, Long userId, Long orgId) {
        return canManage(leaderId, userId, orgId, true);
    }

    public boolean hasPlanningOverride(Long orgId, Long userId) {
        return orgRbacService.hasPermission(orgId, userId, OrgPermission.PLANNING_OVERRIDE);
    }

    public boolean canManage(Long leaderId, Long userId, Long orgId, boolean allowAdminOverride) {
        if (leaderId != null && Objects.equals(leaderId, userId)) {
            return true;
        }
        return allowAdminOverride && hasPlanningOverride(orgId, userId);
    }

    public boolean isManager(Project project, Long userId) {
        return canManage(project, userId, true);
    }

    public boolean canManage(Project project, Long userId, boolean allowAdminOverride) {
        return canManage(project.getLeaderId(), userId, project.getOrgId(), allowAdminOverride);
    }

    public void requireManager(Long creatorId, Long userId, Long orgId) {
        requireManager(creatorId, userId, orgId, true);
    }

    public void requireManager(Long creatorId, Long userId, Long orgId, boolean allowAdminOverride) {
        if (!canManage(creatorId, userId, orgId, allowAdminOverride)) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION);
        }
    }

    public void requireManager(Long creatorId, Long userId, Long orgId, String deniedMessage) {
        requireManager(creatorId, userId, orgId, true, deniedMessage);
    }

    public void requireManager(Long creatorId, Long userId, Long orgId, boolean allowAdminOverride,
                               String deniedMessage) {
        if (!canManage(creatorId, userId, orgId, allowAdminOverride)) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, deniedMessage);
        }
    }

    public Project requireVisibleProject(Long projectId, Long orgId) {
        Project project = projectMapper.selectById(projectId);
        if (project == null || !project.getOrgId().equals(orgId)
                || project.getResourceStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "企划不存在");
        }
        return project;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Project lockEnabledProject(Long projectId, Long orgId) {
        Project project = projectMapper.selectByIdForUpdate(projectId);
        if (project == null || !project.getOrgId().equals(orgId)
                || project.getResourceStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "企划不存在");
        }
        return project;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Project lockManagedProject(Long projectId, Long userId, Long orgId) {
        Project project = lockEnabledProject(projectId, orgId);
        requireManager(project.getLeaderId(), userId, orgId);
        return project;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Project lockManagedProject(Long projectId, Long userId, Long orgId, String deniedMessage) {
        return lockManagedProject(projectId, userId, orgId, true, deniedMessage);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Project lockManagedProject(Long projectId, Long userId, Long orgId, boolean allowAdminOverride,
                                      String deniedMessage) {
        Project project = lockEnabledProject(projectId, orgId);
        requireManager(project.getLeaderId(), userId, orgId, allowAdminOverride, deniedMessage);
        return project;
    }
}
