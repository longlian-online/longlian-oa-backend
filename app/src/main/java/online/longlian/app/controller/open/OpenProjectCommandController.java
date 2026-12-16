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
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.common.util.OpenIdempotencySupport;
import online.longlian.app.infra.event.DomainEventPayloads;
import online.longlian.app.infra.idempotency.OpenWriteCommandService;
import online.longlian.app.pojo.bo.common.TaskFormFieldBO;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.bo.open.IdempotencyCheckParamsBO;
import online.longlian.app.pojo.bo.project.ProjectCreateParamsBO;
import online.longlian.app.pojo.bo.project.ProjectCustomFieldBO;
import online.longlian.app.pojo.bo.project.ProjectTagBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetUpdateParamsBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetUpdateParamsBO.TaskAssigneeParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemCreateParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemCreateResultBO;
import online.longlian.app.pojo.bo.workflow.item.ItemCreatedNodeResultBO;
import online.longlian.app.pojo.bo.workflow.item.ItemNodeCreateParamsBO;
import online.longlian.app.pojo.dto.open.OpenProjectCreateDTO;
import online.longlian.app.pojo.dto.open.OpenProjectItemCreateDTO;
import online.longlian.app.pojo.dto.open.OpenProjectWorkflowPresetUpdateDTO;
import online.longlian.app.pojo.vo.open.OpenProjectItemCreatedVO;
import online.longlian.app.pojo.vo.open.OpenProjectItemNodeVO;
import online.longlian.app.pojo.vo.open.OpenResourceCreatedVO;
import online.longlian.app.pojo.vo.open.OpenSubmitFieldVO;
import online.longlian.app.pojo.vo.open.OpenUserRefVO;
import online.longlian.app.service.project.ProjectMetadataCodec;
import online.longlian.app.service.project.ProjectService;
import online.longlian.app.service.project.ProjectWorkflowPresetService;
import online.longlian.app.service.user.UserSummaryResolver;
import online.longlian.app.service.workflow.item.ItemService;
import online.longlian.common.enumeration.IdempotencySource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 开放面企划与项目创建（/open/v1/projects、/open/v1/projects/{projectId}/items）。
 * 组织与创建人上下文全部来自密钥解出的 principal，写请求均受 X-Idempotency-Key 幂等保护。
 */
@Tag(name = "开放接口-企划与项目创建", description = "密钥认证的企划与项目创建")
@SecurityRequirement(name = "XApiKey")
@RequestMapping("/open/v1/projects")
@RestController
public class OpenProjectCommandController {

    private final OpenWriteCommandService openWriteCommandService;
    private final ProjectService projectService;
    private final ProjectWorkflowPresetService projectWorkflowPresetService;
    private final ItemService itemService;
    private final UserSummaryResolver userSummaryResolver;

    @Autowired
    public OpenProjectCommandController(OpenWriteCommandService openWriteCommandService,
                                        ProjectService projectService,
                                        ProjectWorkflowPresetService projectWorkflowPresetService,
                                        ItemService itemService,
                                        UserSummaryResolver userSummaryResolver) {
        this.openWriteCommandService = openWriteCommandService;
        this.projectService = projectService;
        this.projectWorkflowPresetService = projectWorkflowPresetService;
        this.itemService = itemService;
        this.userSummaryResolver = userSummaryResolver;
    }

    public OpenProjectCommandController(OpenWriteCommandService openWriteCommandService,
                                        ProjectService projectService,
                                        ProjectWorkflowPresetService projectWorkflowPresetService,
                                        ItemService itemService) {
        this(openWriteCommandService, projectService, projectWorkflowPresetService, itemService, null);
    }

    @Operation(summary = "新建企划",
            description = "在当前密钥组织下新建企划并自动加入当前用户的工坊；返回新建企划 ID，同幂等键重发回放首次结果。"
                    + "推荐使用结构化 tags 与 customFields 传入标签及自定义字段（旧版 metadata 字段保留兼容，但不可同时传入）；"
                    + "前置依赖：typeId 及类型必填字段通过 GET /open/v1/projects/types 获取；"
                    + "coverFileId（必填）与 thumbnailFileId（可选）需先调用 POST /open/v1/files（bizType 分别为 cover / thumbnail）"
                    + "拿到 uploadUrl 并完成文件 PUT 直传后再传入",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为新建企划ID",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = OpenResourceCreatedVO.class)))
    @PostMapping
    public Object createProject(HttpServletRequest request,
                                @AuthenticationPrincipal OpenApiPrincipal principal,
                                @Valid @RequestBody OpenProjectCreateDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            String resolvedMetadata = resolveCreateMetadata(dto);
            Long projectId = projectService.createProject(ProjectCreateParamsBO.builder()
                    .orgId(principal.orgId())
                    .creatorId(principal.userId())
                    .title(dto.getTitle())
                    .alias(dto.getAlias())
                    .typeId(dto.getTypeId())
                    .metadata(resolvedMetadata)
                    .description(dto.getDescription() == null ? "" : dto.getDescription())
                    .coverFileId(dto.getCoverFileId())
                    .thumbnailFileId(dto.getThumbnailFileId())
                    .build());
            return new OpenResourceCreatedVO(projectId);
        });
    }

    private String resolveCreateMetadata(OpenProjectCreateDTO dto) {
        boolean hasStructured = dto.getTags() != null || dto.getCustomFields() != null;
        boolean hasLegacy = StringUtils.hasText(dto.getMetadata());
        if (hasStructured && hasLegacy) {
            throw new AppException(ResultCode.PARAM_ERROR, "tags/customFields 与旧版 metadata 字段不可同时传入");
        }
        if (hasStructured) {
            List<ProjectTagBO> tags = dto.getTags() == null ? List.of()
                    : dto.getTags().stream()
                    .map(t -> new ProjectTagBO(t.getKey(), t.getValue(), t.getColor()))
                    .toList();
            List<ProjectCustomFieldBO> fields = dto.getCustomFields() == null ? List.of()
                    : dto.getCustomFields().stream()
                    .map(f -> new ProjectCustomFieldBO(f.getName(), f.getValue()))
                    .toList();
            return ProjectMetadataCodec.encode(tags, fields);
        }
        return hasLegacy ? dto.getMetadata() : "{\"tags\":[]}";
    }

    @Operation(summary = "企划下新建项目",
            description = "仅企划当前负责人本人可创建项目（密钥持有者的管理身份不放大权限），返回新建项目 ID 及生成的节点列表，同幂等键重发回放首次结果。"
                    + "关于 taskTemplateId 与 nodes：taskTemplateId 仅允许当前组织启用中的组织通用模板（不可传个人模板），用于来源溯源与模板中停用原子任务的保留额度，"
                    + "服务端完全按请求体中的 nodes 生成任务流，不会按模板自动补齐；"
                    + "如需按企划默认流程与固定分工建单，可先调用 GET /open/v1/projects/{projectId}/workflow-preset 与 GET /open/v1/task-templates 获取默认模板节点及固定执行人后组装 nodes",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为新建项目ID及已生成的任务流节点列表",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = OpenProjectItemCreatedVO.class)))
    @PostMapping("/{projectId}/items")
    public Object createProjectItem(HttpServletRequest request,
                                    @AuthenticationPrincipal OpenApiPrincipal principal,
                                    @PathVariable Long projectId,
                                    @Valid @RequestBody OpenProjectItemCreateDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            ItemCreateResultBO result = itemService.createProjectItem(ItemCreateParamsBO.builder()
                    .projectId(projectId)
                    .orgId(principal.orgId())
                    .title(dto.getTitle())
                    .taskTemplateId(dto.getTaskTemplateId())
                    .creatorId(principal.userId())
                    .allowAdminOverride(false)
                    .allowPersonalTemplate(false)
                    .nodes(dto.getNodes().stream()
                            .map(node -> ItemNodeCreateParamsBO.builder()
                                    .baseTaskId(node.getBaseTaskId())
                                    .sort(node.getSort())
                                    .parallelSort(node.getParallelSort())
                                    .name(node.getName())
                                    .assigneeId(node.getAssigneeId())
                                    .build())
                            .toList())
                    .build());
            List<ItemCreatedNodeResultBO> createdNodes = result.nodes() == null ? List.of() : result.nodes();
            Map<Long, UserSummaryBO> summaries = resolveAssigneeSummaries(createdNodes);
            List<OpenProjectItemNodeVO> nodes = createdNodes.stream()
                    .map(node -> toCreatedNodeVO(node, summaries))
                    .toList();
            return new OpenProjectItemCreatedVO(result.id(), nodes);
        });
    }

    private Map<Long, UserSummaryBO> resolveAssigneeSummaries(List<ItemCreatedNodeResultBO> nodes) {
        if (userSummaryResolver == null || nodes.isEmpty()) {
            return Map.of();
        }
        List<Long> assigneeIds = nodes.stream()
                .map(ItemCreatedNodeResultBO::assigneeId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (assigneeIds.isEmpty()) {
            return Map.of();
        }
        return userSummaryResolver.resolveByIds(assigneeIds);
    }

    private OpenProjectItemNodeVO toCreatedNodeVO(ItemCreatedNodeResultBO node,
                                                  Map<Long, UserSummaryBO> summaries) {
        OpenProjectItemNodeVO vo = new OpenProjectItemNodeVO();
        vo.setNodeId(node.nodeId());
        vo.setTaskInstanceId(node.taskInstanceId());
        vo.setBaseTaskId(node.baseTaskId());
        vo.setName(node.name());
        vo.setSubmitFields(node.submitFields() == null ? List.of()
                : node.submitFields().stream().map(this::toFieldVO).toList());
        vo.setSort(node.sort());
        vo.setParallelSort(node.parallelSort());
        vo.setTaskStatus(node.taskStatus());
        vo.setRevision(node.revision());
        if (node.assigneeId() != null) {
            UserSummaryBO summary = summaries.get(node.assigneeId());
            String nickname = summary == null ? null : DomainEventPayloads.normalizeNickname(summary.nickname());
            vo.setAssignee(new OpenUserRefVO(node.assigneeId(), nickname));
        }
        return vo;
    }

    private OpenSubmitFieldVO toFieldVO(TaskFormFieldBO field) {
        return new OpenSubmitFieldVO(field.key(), field.label(), field.type(), field.required(), field.options());
    }

    @Operation(summary = "设置企划默认流程与固定分工",
            description = "仅企划负责人本人可设置（密钥持有者的管理身份不放大权限）；defaultTaskTemplateId 仅允许当前组织启用中的组织通用模板（不可传个人模板）；全量覆盖默认流程模板与原子任务固定组员，成功无业务数据，同幂等键重发不重复执行",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @PutMapping("/{projectId}/workflow-preset")
    public Object updateProjectWorkflowPreset(HttpServletRequest request,
                                              @AuthenticationPrincipal OpenApiPrincipal principal,
                                              @PathVariable Long projectId,
                                              @Valid @RequestBody OpenProjectWorkflowPresetUpdateDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            projectWorkflowPresetService.updatePreset(ProjectWorkflowPresetUpdateParamsBO.builder()
                    .projectId(projectId)
                    .orgId(principal.orgId())
                    .operatorId(principal.userId())
                    .allowAdminOverride(false)
                    .allowPersonalTemplate(false)
                    .defaultTaskTemplateId(dto.getDefaultTaskTemplateId())
                    .assignees(dto.getAssignees().stream()
                            .map(item -> TaskAssigneeParamsBO.builder()
                                    .baseTaskId(item.getBaseTaskId())
                                    .userId(item.getUserId())
                                    .build())
                            .toList())
                    .build());
            return null;
        });
    }
}
