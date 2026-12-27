package online.longlian.app.controller.open;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.pojo.bo.project.ProjectAttachmentDownloadParamsBO;
import online.longlian.app.pojo.bo.project.ProjectAttachmentDownloadResultBO;
import online.longlian.app.pojo.bo.project.ProjectAttachmentListParamsBO;
import online.longlian.app.pojo.bo.project.ProjectAttachmentResultBO;
import online.longlian.app.pojo.bo.project.ProjectDetailResultBO;
import online.longlian.app.pojo.bo.project.ProjectMaintainerListResultBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetQueryParamsBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetResultBO;
import online.longlian.app.pojo.dto.open.OpenProjectItemListDTO;
import online.longlian.app.pojo.dto.open.OpenProjectMemberListDTO;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import online.longlian.app.pojo.vo.open.OpenProjectAttachmentVO;
import online.longlian.app.pojo.vo.open.OpenProjectCustomFieldVO;
import online.longlian.app.pojo.vo.open.OpenProjectDetailVO;
import online.longlian.app.pojo.vo.open.OpenProjectItemVO;
import online.longlian.app.pojo.vo.open.OpenProjectMaintainerListVO;
import online.longlian.app.pojo.vo.open.OpenProjectMaintainerVO;
import online.longlian.app.pojo.vo.open.OpenProjectMemberVO;
import online.longlian.app.pojo.vo.open.OpenProjectTagVO;
import online.longlian.app.pojo.vo.open.OpenProjectTypeCustomFieldVO;
import online.longlian.app.pojo.vo.open.OpenProjectTypeVO;
import online.longlian.app.pojo.vo.open.OpenProjectWorkflowPresetVO;
import online.longlian.app.pojo.vo.open.OpenProjectWorkflowPresetVO.OpenProjectTaskAssigneeVO;
import online.longlian.app.pojo.vo.open.OpenReadUrlVO;
import online.longlian.app.service.project.ProjectAttachmentService;
import online.longlian.app.service.project.ProjectMaintainerService;
import online.longlian.app.service.project.ProjectMetadataCodec;
import online.longlian.app.service.project.ProjectService;
import online.longlian.app.service.project.ProjectWorkflowPresetService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 开放面企划只读查询。组织上下文全部来自密钥解出的 principal，不接受请求指定。
 */
@RequiredArgsConstructor
@Tag(name = "开放接口-企划查询", description = "密钥认证的企划详情、成员、类型、项目、附件")
@SecurityRequirement(name = "XApiKey")
@RequestMapping("/open/v1/projects")
@RestController
public class OpenProjectReadController {

    private final ProjectService projectService;
    private final ProjectMaintainerService projectMaintainerService;
    private final ProjectAttachmentService projectAttachmentService;
    private final ProjectWorkflowPresetService projectWorkflowPresetService;
    private final OpenProjectMemberService openProjectMemberService;
    private final OpenProjectItemService openProjectItemService;

    @Operation(summary = "企划详情", description = "返回企划完整信息、负责人、管理权标识（canManage）、进度统计及结构化标签与自定义字段")
    @GetMapping("/{projectId}")
    public OpenProjectDetailVO getProjectDetail(
            @AuthenticationPrincipal OpenApiPrincipal principal,
            @PathVariable Long projectId) {
        ProjectDetailResultBO bo = projectService.getProjectDetail(projectId, principal.userId(), principal.orgId());
        ProjectMetadataCodec.ParsedMetadata parsed = ProjectMetadataCodec.parse(bo.getMetadata());
        OpenProjectDetailVO vo = new OpenProjectDetailVO();
        vo.setId(bo.getId());
        vo.setTitle(bo.getTitle());
        vo.setAlias(bo.getAlias());
        vo.setCoverUrl(bo.getCoverUrl());
        vo.setThumbnailUrl(bo.getThumbnailUrl());
        vo.setTypeId(bo.getTypeId());
        vo.setTypeName(bo.getTypeName());
        vo.setStatus(bo.getStatus());
        vo.setDescription(bo.getDescription());
        vo.setCreatorId(bo.getCreatorId());
        vo.setCreatorNickname(bo.getCreatorNickname());
        vo.setLeaderId(bo.getLeaderId());
        vo.setLeaderNickname(bo.getLeaderNickname());
        vo.setCreator(Boolean.TRUE.equals(bo.getIsCreator()));
        vo.setLeader(Boolean.TRUE.equals(bo.getIsLeader()));
        vo.setMaintainer(Boolean.TRUE.equals(bo.getIsMaintainer()));
        vo.setCanManage(Boolean.TRUE.equals(bo.getCanManage()));
        vo.setCanAdminister(Boolean.TRUE.equals(bo.getCanAdminister()));
        vo.setInWorkshop(Boolean.TRUE.equals(bo.getInWorkshop()));
        vo.setHasItems(Boolean.TRUE.equals(bo.getHasItems()));
        vo.setProgressPercent(bo.getProgressPercent());
        vo.setClaimedTaskCount(bo.getClaimedTaskCount());
        vo.setPendingTaskCount(bo.getPendingTaskCount());
        vo.setTags(parsed.tags().stream()
                .map(tag -> new OpenProjectTagVO(tag.key(), tag.value(), tag.color()))
                .toList());
        vo.setCustomFields(parsed.customFields().stream()
                .map(field -> new OpenProjectCustomFieldVO(field.name(), field.value()))
                .toList());
        vo.setCreatedAt(bo.getCreatedAt());
        vo.setUpdatedAt(bo.getUpdatedAt());
        return vo;
    }

    @Operation(summary = "企划成员列表", description = "userId 键集游标，顺序翻页；无 updatedSince")
    @GetMapping("/{projectId}/members")
    public OpenPageVO<OpenProjectMemberVO> listProjectMembers(
            @AuthenticationPrincipal OpenApiPrincipal principal,
            @PathVariable Long projectId,
            @Valid OpenProjectMemberListDTO dto) {
        return openProjectMemberService.listProjectMembers(projectId, principal.orgId(), dto);
    }

    @Operation(summary = "企划维护者列表", description = "返回当前企划启用中的维护者列表及上限")
    @GetMapping("/{projectId}/maintainers")
    public OpenProjectMaintainerListVO listProjectMaintainers(
            @AuthenticationPrincipal OpenApiPrincipal principal,
            @PathVariable Long projectId) {
        ProjectMaintainerListResultBO result = projectMaintainerService.listMaintainers(projectId, principal.orgId());
        List<OpenProjectMaintainerVO> items = result.list().stream()
                .map(item -> new OpenProjectMaintainerVO(item.userId(), item.nickname(), item.createdAt()))
                .toList();
        return new OpenProjectMaintainerListVO(items, result.maxCount());
    }

    @Operation(summary = "启用中的企划类型列表", description = "含各类型关联的预置自定义字段及必填规则")
    @GetMapping("/types")
    public List<OpenProjectTypeVO> listProjectTypes(
            @AuthenticationPrincipal OpenApiPrincipal principal) {
        return projectService.getProjectTypes(principal.orgId()).stream()
                .map(type -> new OpenProjectTypeVO(
                        type.getId(),
                        type.getName(),
                        type.getCustomFields() == null ? List.of()
                                : type.getCustomFields().stream()
                                .map(f -> new OpenProjectTypeCustomFieldVO(
                                        f.getPresetFieldId(), f.getName(), f.getRequired()))
                                .toList()))
                .toList();
    }

    @Operation(summary = "企划下项目列表", description = "cursor + updatedSince；不含节点结构，节点走任务流接口")
    @GetMapping("/{projectId}/items")
    public OpenPageVO<OpenProjectItemVO> listProjectItems(
            @AuthenticationPrincipal OpenApiPrincipal principal,
            @PathVariable Long projectId,
            @Valid OpenProjectItemListDTO dto) {
        return openProjectItemService.listProjectItems(projectId, principal.orgId(), dto);
    }

    @Operation(summary = "企划附件列表", description = "仅元信息，读取链接按次签发")
    @GetMapping("/{projectId}/attachments")
    public List<OpenProjectAttachmentVO> listProjectAttachments(
            @AuthenticationPrincipal OpenApiPrincipal principal,
            @PathVariable Long projectId) {
        return projectAttachmentService.getProjectAttachments(ProjectAttachmentListParamsBO.builder()
                        .projectId(projectId)
                        .orgId(principal.orgId())
                        .build())
                .stream()
                .map(this::toAttachmentVO)
                .toList();
    }

    @Operation(summary = "企划附件读取链接", description = "按次签发，返回读取地址与到期时间；ID 为列表返回的 fileId")
    @GetMapping("/{projectId}/attachments/{fileId}/read-url")
    public OpenReadUrlVO getProjectAttachmentReadUrl(
            @AuthenticationPrincipal OpenApiPrincipal principal,
            @PathVariable Long projectId,
            @Parameter(description = "文件ID") @PathVariable Long fileId) {
        ProjectAttachmentDownloadResultBO bo = projectAttachmentService.getProjectAttachmentDownloadByFileId(
                ProjectAttachmentDownloadParamsBO.builder()
                        .projectId(projectId)
                        .fileId(fileId)
                        .orgId(principal.orgId())
                        .build());
        return new OpenReadUrlVO(bo.getReadUrl(), bo.getExpireAt());
    }

    @Operation(summary = "企划默认流程与固定分工",
            description = "企划当前负责人或具备企划代管权限的成员可查询；仅暴露启用中的组织通用模板，非组织通用模板、停用原子任务或组员按未设置过滤返回")
    @GetMapping("/{projectId}/workflow-preset")
    public OpenProjectWorkflowPresetVO getProjectWorkflowPreset(
            @AuthenticationPrincipal OpenApiPrincipal principal,
            @PathVariable Long projectId) {
        ProjectWorkflowPresetResultBO bo = projectWorkflowPresetService.getPreset(
                ProjectWorkflowPresetQueryParamsBO.builder()
                        .projectId(projectId)
                        .orgId(principal.orgId())
                        .viewerUserId(principal.userId())
                        .allowAdminOverride(true)
                        .build());
        Long usableTemplateId = bo.isTemplateUsable() ? bo.getDefaultTaskTemplateId() : null;
        String usableTemplateName = bo.isTemplateUsable() ? bo.getDefaultTaskTemplateName() : null;
        return OpenProjectWorkflowPresetVO.builder()
                .defaultTaskTemplateId(usableTemplateId)
                .defaultTaskTemplateName(usableTemplateName)
                .assignees(bo.getAssignees().stream()
                        .map(item -> OpenProjectTaskAssigneeVO.builder()
                                .baseTaskId(item.getBaseTaskId())
                                .baseTaskName(item.getBaseTaskName())
                                .userId(item.getUserId())
                                .nickname(item.getNickname())
                                .build())
                        .toList())
                .build();
    }

    private OpenProjectAttachmentVO toAttachmentVO(ProjectAttachmentResultBO bo) {
        OpenProjectAttachmentVO vo = new OpenProjectAttachmentVO();
        vo.setId(bo.getId());
        vo.setFileId(bo.getFileId());
        vo.setName(bo.getFileName());
        vo.setSize(bo.getFileSize());
        vo.setMime(bo.getFileMime());
        vo.setUploaderId(bo.getUploaderId());
        vo.setUploaderName(bo.getUploaderName());
        vo.setCreatedAt(bo.getCreatedAt());
        return vo;
    }
}
