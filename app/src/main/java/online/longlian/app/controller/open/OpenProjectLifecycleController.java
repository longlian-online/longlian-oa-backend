package online.longlian.app.controller.open;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.common.util.OpenIdempotencySupport;
import online.longlian.app.infra.idempotency.OpenWriteCommandService;
import online.longlian.app.pojo.bo.open.IdempotencyCheckParamsBO;
import online.longlian.app.pojo.bo.project.ProjectAttachmentCreateParamsBO;
import online.longlian.app.pojo.bo.project.ProjectAttachmentDeleteParamsBO;
import online.longlian.app.pojo.bo.project.ProjectCustomFieldBO;
import online.longlian.app.pojo.bo.project.ProjectDeleteParamsBO;
import online.longlian.app.pojo.bo.project.ProjectMaintainerMutationParamsBO;
import online.longlian.app.pojo.bo.project.ProjectPatchParamsBO;
import online.longlian.app.pojo.bo.project.ProjectTagBO;
import online.longlian.app.pojo.bo.project.ProjectTransferLeaderParamsBO;
import online.longlian.app.pojo.bo.project.ProjectUpdateParamsBO;
import online.longlian.app.pojo.bo.project.workshop.ProjectWorkshopAddParamsBO;
import online.longlian.app.pojo.bo.project.workshop.ProjectWorkshopRemoveParamsBO;
import online.longlian.app.pojo.dto.open.OpenDeletionReasonDTO;
import online.longlian.app.pojo.dto.open.OpenProjectAttachmentCreateDTO;
import online.longlian.app.pojo.dto.open.OpenProjectCustomFieldDTO;
import online.longlian.app.pojo.dto.open.OpenProjectMaintainerAddDTO;
import online.longlian.app.pojo.dto.open.OpenProjectPatchDTO;
import online.longlian.app.pojo.dto.open.OpenProjectTagDTO;
import online.longlian.app.pojo.dto.open.OpenProjectTransferLeaderDTO;
import online.longlian.app.pojo.dto.open.OpenProjectUpdateDTO;
import online.longlian.app.pojo.vo.open.OpenResourceCreatedVO;
import online.longlian.app.service.project.ProjectAttachmentService;
import online.longlian.app.service.project.ProjectMaintainerService;
import online.longlian.app.service.project.ProjectMetadataCodec;
import online.longlian.app.service.project.ProjectService;
import online.longlian.app.usecase.deletion.DeletionRequestService;
import online.longlian.common.enumeration.IdempotencySource;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 开放面企划生命周期管理：全量编辑、局部更新、转移负责人、删除/删除申请、公共附件绑定/删除与个人工坊进出。
 * 负责人管理操作允许企划当前负责人或具备企划代管权限（org:planning-override）的成员执行（allowAdminOverride = true）。
 */
@RequiredArgsConstructor
@Tag(name = "开放接口-企划生命周期", description = "密钥认证的企划编辑、负责人转移、删除、附件与个人工坊管理")
@SecurityRequirement(name = "XApiKey")
@RequestMapping("/open/v1/projects/{projectId}")
@RestController
public class OpenProjectLifecycleController {

    private final OpenWriteCommandService openWriteCommandService;
    private final ProjectService projectService;
    private final ProjectMaintainerService projectMaintainerService;
    private final ProjectAttachmentService projectAttachmentService;
    private final DeletionRequestService deletionRequestService;

    @Operation(summary = "全量编辑企划",
            description = "企划当前负责人或具备企划代管权限的成员可操作；全量覆盖标题、别名、简介、标签与自定义字段；"
                    + "typeId、status、coverFileId、thumbnailFileId 省略时保留原值；修改标题时同步更新待审删除申请快照",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @PutMapping
    public Object updateProject(HttpServletRequest request,
                                @AuthenticationPrincipal OpenApiPrincipal principal,
                                @PathVariable Long projectId,
                                @Valid @RequestBody OpenProjectUpdateDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            String metadata = ProjectMetadataCodec.encode(toTagBOs(dto.getTags()), toFieldBOs(dto.getCustomFields()));
            projectService.updateProject(ProjectUpdateParamsBO.builder()
                    .projectId(projectId)
                    .orgId(principal.orgId())
                    .userId(principal.userId())
                    .allowAdminOverride(true)
                    .title(dto.getTitle().trim())
                    .alias(dto.getAlias().trim())
                    .description(dto.getDescription())
                    .metadata(metadata)
                    .typeId(dto.getTypeId())
                    .status(dto.getStatus())
                    .coverFileId(dto.getCoverFileId())
                    .thumbnailFileId(dto.getThumbnailFileId())
                    .build());
            return null;
        });
    }

    @Operation(summary = "局部更新企划",
            description = "企划当前负责人或具备企划代管权限的成员可操作；至少提供一个变更字段，未传（省略或 null）字段严格保留库内原值；"
                    + "tags 与 customFields 彼此独立与现有记录合并（传 [] 才清空对应项），合并后校验目标类型必填字段",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @PatchMapping
    public Object patchProject(HttpServletRequest request,
                               @AuthenticationPrincipal OpenApiPrincipal principal,
                               @PathVariable Long projectId,
                               @Valid @RequestBody OpenProjectPatchDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            if (dto.hasNoField()) {
                throw new AppException(ResultCode.PARAM_ERROR, "请至少提供一个要修改的字段");
            }
            String title = normalizeOptionalNonBlank(dto.getTitle(), "企划名不能为空");
            String alias = normalizeOptionalNonBlank(dto.getAlias(), "别名不能为空");
            projectService.patchProject(ProjectPatchParamsBO.builder()
                    .projectId(projectId)
                    .orgId(principal.orgId())
                    .userId(principal.userId())
                    .allowAdminOverride(true)
                    .title(title)
                    .alias(alias)
                    .description(dto.getDescription())
                    .tags(dto.getTags() == null ? null : toTagBOs(dto.getTags()))
                    .customFields(dto.getCustomFields() == null ? null : toFieldBOs(dto.getCustomFields()))
                    .typeId(dto.getTypeId())
                    .status(dto.getStatus())
                    .coverFileId(dto.getCoverFileId())
                    .thumbnailFileId(dto.getThumbnailFileId())
                    .build());
            return null;
        });
    }

    @Operation(summary = "转移企划负责人",
            description = "企划当前负责人或具备企划代管权限的成员可将负责人身份转移给本组织启用中的其他成员，并自动将其加入工坊、发送站内通知；原负责人不保留维护者权限",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @PutMapping("/leader")
    public Object transferLeader(HttpServletRequest request,
                                 @AuthenticationPrincipal OpenApiPrincipal principal,
                                 @PathVariable Long projectId,
                                 @Valid @RequestBody OpenProjectTransferLeaderDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            projectService.transferLeader(ProjectTransferLeaderParamsBO.builder()
                    .projectId(projectId)
                    .orgId(principal.orgId())
                    .operatorId(principal.userId())
                    .newLeaderId(dto.getLeaderId())
                    .allowAdminOverride(true)
                    .build());
            return null;
        });
    }

    @Operation(summary = "添加企划维护者",
            description = "仅企划负责人或具备企划代管权限的成员可添加维护者（最多 10 人），任命后自动加入企划工坊并发送站内通知",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @PostMapping("/maintainers")
    public Object addMaintainer(HttpServletRequest request,
                                @AuthenticationPrincipal OpenApiPrincipal principal,
                                @PathVariable Long projectId,
                                @Valid @RequestBody OpenProjectMaintainerAddDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            projectMaintainerService.addMaintainer(ProjectMaintainerMutationParamsBO.builder()
                    .projectId(projectId)
                    .orgId(principal.orgId())
                    .operatorId(principal.userId())
                    .targetUserId(dto.getUserId())
                    .allowAdminOverride(true)
                    .build());
            return null;
        });
    }

    @Operation(summary = "移除企划维护者",
            description = "仅企划负责人或具备企划代管权限的成员可移除维护者，移除后发送站内通知",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @DeleteMapping("/maintainers/{userId}")
    public Object removeMaintainer(HttpServletRequest request,
                                   @AuthenticationPrincipal OpenApiPrincipal principal,
                                   @PathVariable Long projectId,
                                   @PathVariable Long userId) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            projectMaintainerService.removeMaintainer(ProjectMaintainerMutationParamsBO.builder()
                    .projectId(projectId)
                    .orgId(principal.orgId())
                    .operatorId(principal.userId())
                    .targetUserId(userId)
                    .allowAdminOverride(true)
                    .build());
            return null;
        });
    }

    @Operation(summary = "删除企划",
            description = "企划当前负责人或具备企划代管权限的成员可删除尚无任何项目的企划；企划下已存在项目时请改调提交删除申请接口",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @DeleteMapping
    public Object deleteProject(HttpServletRequest request,
                                @AuthenticationPrincipal OpenApiPrincipal principal,
                                @PathVariable Long projectId) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            projectService.deleteProject(ProjectDeleteParamsBO.builder()
                    .projectId(projectId)
                    .orgId(principal.orgId())
                    .userId(principal.userId())
                    .allowAdminOverride(true)
                    .build());
            return null;
        });
    }

    @Operation(summary = "提交企划删除申请",
            description = "企划下已有项目时，由企划当前负责人或具备企划代管权限的成员提交删除申请，待组织审核通过后删除",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @PostMapping("/deletion-requests")
    public Object createProjectDeletionRequest(HttpServletRequest request,
                                               @AuthenticationPrincipal OpenApiPrincipal principal,
                                               @PathVariable Long projectId,
                                               @Valid @RequestBody OpenDeletionReasonDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            deletionRequestService.createProjectRequest(
                    projectId, principal.userId(), principal.orgId(), dto.getReason(), true);
            return null;
        });
    }

    @Operation(summary = "绑定企划公共附件",
            description = "企划当前负责人或具备企划代管权限的成员可操作；fileId 须为当前密钥用户在本组织上传且未绑定的 project_attachment 资源",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为新建附件关联记录ID",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = OpenResourceCreatedVO.class)))
    @PostMapping("/attachments")
    public Object createProjectAttachment(HttpServletRequest request,
                                          @AuthenticationPrincipal OpenApiPrincipal principal,
                                          @PathVariable Long projectId,
                                          @Valid @RequestBody OpenProjectAttachmentCreateDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            Long attachmentId = projectAttachmentService.createProjectAttachment(
                    ProjectAttachmentCreateParamsBO.builder()
                            .projectId(projectId)
                            .fileId(dto.getFileId())
                            .userId(principal.userId())
                            .orgId(principal.orgId())
                            .allowAdminOverride(true)
                            .build());
            return new OpenResourceCreatedVO(attachmentId);
        });
    }

    @Operation(summary = "删除企划公共附件",
            description = "企划当前负责人或具备企划代管权限的成员可操作；attachmentId 为企划附件列表返回的 id 字段",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @DeleteMapping("/attachments/{attachmentId}")
    public Object deleteProjectAttachment(HttpServletRequest request,
                                          @AuthenticationPrincipal OpenApiPrincipal principal,
                                          @PathVariable Long projectId,
                                          @PathVariable Long attachmentId) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            projectAttachmentService.deleteProjectAttachment(
                    ProjectAttachmentDeleteParamsBO.builder()
                            .projectId(projectId)
                            .attachmentId(attachmentId)
                            .userId(principal.userId())
                            .orgId(principal.orgId())
                            .allowAdminOverride(true)
                            .build());
            return null;
        });
    }

    @Operation(summary = "添加企划到个人工坊",
            description = "将指定企划加入当前密钥用户的个人工坊，已添加时幂等成功",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @PostMapping("/workshop")
    public Object addToWorkshop(HttpServletRequest request,
                                @AuthenticationPrincipal OpenApiPrincipal principal,
                                @PathVariable Long projectId) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            projectService.addToWorkshop(ProjectWorkshopAddParamsBO.builder()
                    .projectId(projectId)
                    .userId(principal.userId())
                    .orgId(principal.orgId())
                    .build());
            return null;
        });
    }

    @Operation(summary = "将企划移出个人工坊",
            description = "从当前密钥用户个人工坊移除企划；当前企划负责人或在企划内仍有已接取未完成任务时拒绝移出",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @DeleteMapping("/workshop")
    public Object removeFromWorkshop(HttpServletRequest request,
                                     @AuthenticationPrincipal OpenApiPrincipal principal,
                                     @PathVariable Long projectId) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            projectService.removeFromWorkshop(ProjectWorkshopRemoveParamsBO.builder()
                    .projectId(projectId)
                    .userId(principal.userId())
                    .orgId(principal.orgId())
                    .build());
            return null;
        });
    }

    private String normalizeOptionalNonBlank(String value, String emptyMessage) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            throw new AppException(ResultCode.PARAM_ERROR, emptyMessage);
        }
        return trimmed;
    }

    private List<ProjectTagBO> toTagBOs(List<OpenProjectTagDTO> tags) {
        if (tags == null) {
            return List.of();
        }
        return tags.stream()
                .map(t -> new ProjectTagBO(t.getKey(), t.getValue(), t.getColor()))
                .toList();
    }

    private List<ProjectCustomFieldBO> toFieldBOs(List<OpenProjectCustomFieldDTO> fields) {
        if (fields == null) {
            return List.of();
        }
        return fields.stream()
                .map(f -> new ProjectCustomFieldBO(f.getName(), f.getValue()))
                .toList();
    }
}
