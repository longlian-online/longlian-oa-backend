package online.longlian.app.service.app.project;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.common.enumeration.Status;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/**
 * 企划可见性与管理权统一判定组件。
 * 管理权定义为：企划创建者，或本组织启用中的组织所有者、组织管理员。
 */
@Component
@RequiredArgsConstructor
public class PlanningAccessPolicy {

    private final ProjectMapper projectMapper;
    private final OrganizationMembershipService organizationMembershipService;

    public boolean isManager(Long creatorId, Long userId, Long orgId) {
        if (creatorId != null && Objects.equals(creatorId, userId)) {
            return true;
        }
        return organizationMembershipService.isEnabledAdministrator(userId, orgId);
    }

    public boolean isManager(Project project, Long userId) {
        return isManager(project.getCreatorId(), userId, project.getOrgId());
    }

    public void requireManager(Long creatorId, Long userId, Long orgId) {
        if (!isManager(creatorId, userId, orgId)) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION);
        }
    }

    public void requireManager(Long creatorId, Long userId, Long orgId, String deniedMessage) {
        if (!isManager(creatorId, userId, orgId)) {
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
        requireManager(project.getCreatorId(), userId, orgId);
        return project;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Project lockManagedProject(Long projectId, Long userId, Long orgId, String deniedMessage) {
        Project project = lockEnabledProject(projectId, orgId);
        requireManager(project.getCreatorId(), userId, orgId, deniedMessage);
        return project;
    }
}
