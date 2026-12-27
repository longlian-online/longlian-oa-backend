package online.longlian.app.service.project;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ProjectAttachmentMapper;
import online.longlian.app.pojo.bo.project.ProjectAccessParamsBO;
import online.longlian.app.pojo.bo.project.ProjectAttachmentCreateParamsBO;
import online.longlian.app.pojo.bo.project.ProjectAttachmentDeleteParamsBO;
import online.longlian.app.pojo.bo.project.ProjectAttachmentDownloadParamsBO;
import online.longlian.app.pojo.bo.project.ProjectAttachmentDownloadResultBO;
import online.longlian.app.pojo.bo.project.ProjectAttachmentListParamsBO;
import online.longlian.app.pojo.bo.project.ProjectAttachmentResultBO;
import online.longlian.app.pojo.bo.common.ActivatedResourceResultBO;
import online.longlian.app.pojo.bo.common.ActivatedResourceReadResultBO;
import online.longlian.app.pojo.bo.common.ResourceBindParamsBO;
import online.longlian.app.pojo.entity.ProjectAttachment;
import online.longlian.app.service.user.UserService;
import online.longlian.app.infra.storage.ResourceService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class ProjectAttachmentService {

    /** 企划附件的资源业务类型；文件元信息仍由 resource 表承载。 */
    private static final String BIZ_TYPE = "project_attachment";

    private final ProjectAttachmentMapper projectAttachmentMapper;
    private final ProjectService projectService;
    private final ResourceService resourceService;
    private final UserService userService;
    private final ProjectAttachmentHandler projectAttachmentHandler;
    private final Clock clock;

    public List<ProjectAttachmentResultBO> getProjectAttachments(ProjectAttachmentListParamsBO params) {
        projectService.requireVisibleProject(new ProjectAccessParamsBO(params.getProjectId(), params.getOrgId()));
        List<ProjectAttachment> attachments = projectAttachmentMapper.selectList(
                new LambdaQueryWrapper<ProjectAttachment>()
                        .eq(ProjectAttachment::getProjectId, params.getProjectId())
                        .orderByDesc(ProjectAttachment::getCreatedAt)
                        .orderByDesc(ProjectAttachment::getId));
        if (attachments.isEmpty()) {
            return List.of();
        }
        List<Long> fileIds = attachments.stream().map(ProjectAttachment::getFileId).distinct().toList();
        Map<Long, ActivatedResourceResultBO> resources = resourceService.findActivated(
                BIZ_TYPE, params.getProjectId(), params.getOrgId(), fileIds);
        Map<Long, String> uploaderNames = userService.displayNames(
                attachments.stream().map(ProjectAttachment::getUploaderId).distinct().toList());
        return attachments.stream()
                .filter(attachment -> resources.containsKey(attachment.getFileId()))
                .map(attachment -> {
                    ActivatedResourceResultBO resource = resources.get(attachment.getFileId());
                    return ProjectAttachmentResultBO.builder()
                            .id(attachment.getId())
                            .fileId(attachment.getFileId())
                            .fileName(resource.fileName())
                            .fileSize(resource.fileSize())
                            .fileMime(resource.fileMime())
                            .uploaderId(attachment.getUploaderId())
                            .uploaderName(uploaderNames.get(attachment.getUploaderId()))
                            .createdAt(attachment.getCreatedAt())
                            .build();
                })
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public Long createProjectAttachment(ProjectAttachmentCreateParamsBO params) {
        requireProjectCreator(params.getProjectId(), params.getUserId(), params.getOrgId(),
                params.isAllowAdminOverride());
        resourceService.bindBizResource(ResourceBindParamsBO.builder()
                .resourceId(params.getFileId())
                .bizType(BIZ_TYPE)
                .bizId(params.getProjectId())
                .creatorId(params.getUserId())
                .orgId(params.getOrgId())
                .build());
        LocalDateTime now = LocalDateTime.now(clock);
        ProjectAttachment entity = ProjectAttachment.builder()
                .projectId(params.getProjectId())
                .fileId(params.getFileId())
                .uploaderId(params.getUserId())
                .createdAt(now)
                .updatedAt(now)
                .build();
        projectAttachmentMapper.insert(entity);
        return entity.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteProjectAttachment(ProjectAttachmentDeleteParamsBO params) {
        requireProjectCreator(params.getProjectId(), params.getUserId(), params.getOrgId(),
                params.isAllowAdminOverride());
        ProjectAttachment attachment = requireAttachment(params.getProjectId(), params.getAttachmentId());
        projectAttachmentHandler.deleteAttachment(attachment);
    }

    public ProjectAttachmentDownloadResultBO getProjectAttachmentDownload(ProjectAttachmentDownloadParamsBO params) {
        projectService.requireVisibleProject(new ProjectAccessParamsBO(params.getProjectId(), params.getOrgId()));
        ProjectAttachment attachment = requireAttachment(params.getProjectId(), params.getAttachmentId());
        return signAttachmentDownload(attachment, params.getProjectId(), params.getOrgId());
    }

    public ProjectAttachmentDownloadResultBO getProjectAttachmentDownloadByFileId(ProjectAttachmentDownloadParamsBO params) {
        projectService.requireVisibleProject(new ProjectAccessParamsBO(params.getProjectId(), params.getOrgId()));
        ProjectAttachment attachment = requireAttachmentByFileId(params.getProjectId(), params.getFileId());
        return signAttachmentDownload(attachment, params.getProjectId(), params.getOrgId());
    }

    private ProjectAttachmentDownloadResultBO signAttachmentDownload(ProjectAttachment attachment, Long projectId, Long orgId) {
        Map<Long, ActivatedResourceResultBO> matched = resourceService.findActivated(
                BIZ_TYPE, projectId, orgId, List.of(attachment.getFileId()));
        ActivatedResourceResultBO resource = matched.get(attachment.getFileId());
        if (resource == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "附件不存在");
        }
        ActivatedResourceReadResultBO read = resourceService.signDownload(resource);
        return ProjectAttachmentDownloadResultBO.builder()
                .readUrl(read.readUrl())
                .expireAt(read.expiresAt())
                .build();
    }

    private ProjectAttachment requireAttachment(Long projectId, Long attachmentId) {
        ProjectAttachment attachment = projectAttachmentMapper.selectOne(new LambdaQueryWrapper<ProjectAttachment>()
                .eq(ProjectAttachment::getId, attachmentId)
                .eq(ProjectAttachment::getProjectId, projectId));
        if (attachment == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "附件不存在");
        }
        return attachment;
    }

    private ProjectAttachment requireAttachmentByFileId(Long projectId, Long fileId) {
        ProjectAttachment attachment = projectAttachmentMapper.selectOne(new LambdaQueryWrapper<ProjectAttachment>()
                .eq(ProjectAttachment::getProjectId, projectId)
                .eq(ProjectAttachment::getFileId, fileId)
                .last("LIMIT 1"));
        if (attachment == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "附件不存在");
        }
        return attachment;
    }

    /** 附件属于企划编辑范围；加锁保证与企划删除互斥。负责人、维护者和（允许代管时）本组织管理者可增删。 */
    private void requireProjectCreator(Long projectId, Long userId, Long orgId, boolean allowAdminOverride) {
        Long leaderId = projectService.lockEnabledProject(new ProjectAccessParamsBO(projectId, orgId)).effectiveLeaderId();
        if (!Objects.equals(leaderId, userId)
                && !projectService.isPlanningManager(projectId, leaderId, userId, orgId, allowAdminOverride)) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "仅企划负责人、维护者或具备企划代管权限的成员可编辑附件");
        }
    }
}
