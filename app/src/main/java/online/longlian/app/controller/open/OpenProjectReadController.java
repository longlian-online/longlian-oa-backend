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
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetQueryParamsBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetResultBO;
import online.longlian.app.pojo.dto.open.OpenProjectItemListDTO;
import online.longlian.app.pojo.dto.open.OpenProjectMemberListDTO;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import online.longlian.app.pojo.vo.open.OpenProjectAttachmentVO;
import online.longlian.app.pojo.vo.open.OpenProjectDetailVO;
import online.longlian.app.pojo.vo.open.OpenProjectItemVO;
import online.longlian.app.pojo.vo.open.OpenProjectMemberVO;
import online.longlian.app.pojo.vo.open.OpenProjectTypeVO;
import online.longlian.app.pojo.vo.open.OpenProjectWorkflowPresetVO;
import online.longlian.app.pojo.vo.open.OpenProjectWorkflowPresetVO.OpenProjectTaskAssigneeVO;
import online.longlian.app.pojo.vo.open.OpenReadUrlVO;
import online.longlian.app.service.project.ProjectAttachmentService;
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
    private final ProjectAttachmentService projectAttachmentService;
    private final ProjectWorkflowPresetService projectWorkflowPresetService;
    private final OpenProjectMemberService openProjectMemberService;
    private final OpenProjectItemService openProjectItemService;

    @Operation(summary = "企划详情", description = "不含管理视角字段与进度统计")
    @GetMapping("/{projectId}")
    public OpenProjectDetailVO getProjectDetail(
            @AuthenticationPrincipal OpenApiPrincipal principal,
            @PathVariable Long projectId) {
        ProjectDetailResultBO bo = projectService.getProjectDetail(projectId, principal.userId(), principal.orgId());
        OpenProjectDetailVO vo = new OpenProjectDetailVO();
        vo.setId(bo.getId());
        vo.setTitle(bo.getTitle());
        vo.setAlias(bo.getAlias());
        vo.setCoverUrl(bo.getCoverUrl());
        vo.setThumbnailUrl(bo.getThumbnailUrl());
        vo.setTypeId(bo.getTypeId());
        vo.setStatus(bo.getStatus());
        vo.setDescription(bo.getDescription());
        vo.setCreator(Boolean.TRUE.equals(bo.getIsCreator()));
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

    @Operation(summary = "启用中的企划类型列表")
    @GetMapping("/types")
    public List<OpenProjectTypeVO> listProjectTypes(
            @AuthenticationPrincipal OpenApiPrincipal principal) {
        return projectService.getProjectTypes(principal.orgId()).stream()
                .map(type -> new OpenProjectTypeVO(type.getId(), type.getName()))
                .toList();
    }

    @Operation(summary = "企划下项目列表",
            description = "cursor + updatedSince（以项目更新时间为准）；附带任务流节点摘要（含 taskInstanceId、状态与 revision），提交表单快照走任务流接口")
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
            description = "仅企划负责人本人可查询（密钥持有者的管理身份不放大权限）；工作流模板、原子任务或组员被禁用时按未设置过滤返回")
    @GetMapping("/{projectId}/workflow-preset")
    public OpenProjectWorkflowPresetVO getProjectWorkflowPreset(
            @AuthenticationPrincipal OpenApiPrincipal principal,
            @PathVariable Long projectId) {
        ProjectWorkflowPresetResultBO bo = projectWorkflowPresetService.getPreset(
                ProjectWorkflowPresetQueryParamsBO.builder()
                        .projectId(projectId)
                        .orgId(principal.orgId())
                        .viewerUserId(principal.userId())
                        .allowAdminOverride(false)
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
