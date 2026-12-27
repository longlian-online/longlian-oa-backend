package online.longlian.app.controller.app;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.enumeration.OrganizationDeclaration;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.project.ProjectMemberListParamsBO;
import online.longlian.app.pojo.bo.project.ProjectMemberResultBO;
import online.longlian.app.pojo.dto.common.PageRequestDTO;
import online.longlian.app.pojo.vo.app.ProjectMemberVO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.project.ProjectCreateParamsBO;
import online.longlian.app.pojo.bo.project.ProjectDeleteParamsBO;
import online.longlian.app.pojo.bo.project.ProjectDetailResultBO;
import online.longlian.app.pojo.bo.project.ProjectListParamsBO;
import online.longlian.app.pojo.bo.project.ProjectListResultBO;
import online.longlian.app.pojo.bo.project.ProjectMaintainerListResultBO;
import online.longlian.app.pojo.bo.project.ProjectMaintainerMutationParamsBO;
import online.longlian.app.pojo.bo.project.ProjectTransferLeaderParamsBO;
import online.longlian.app.pojo.bo.project.ProjectUpdateParamsBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetQueryParamsBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetResultBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetUpdateParamsBO;
import online.longlian.app.pojo.bo.project.workshop.ProjectWorkshopAddParamsBO;
import online.longlian.app.pojo.bo.project.workshop.ProjectWorkshopRemoveParamsBO;
import online.longlian.app.pojo.dto.app.DeletionReasonDTO;
import online.longlian.app.usecase.deletion.DeletionRequestService;
import online.longlian.app.pojo.dto.app.ProjectCreateDTO;
import online.longlian.app.pojo.dto.app.ProjectListDTO;
import online.longlian.app.pojo.dto.app.ProjectMaintainerAddDTO;
import online.longlian.app.pojo.dto.app.ProjectTransferLeaderDTO;
import online.longlian.app.pojo.dto.app.ProjectUpdateDTO;
import online.longlian.app.pojo.dto.app.ProjectWorkflowPresetUpdateDTO;
import online.longlian.app.pojo.bo.project.ProjectTypeInfoResultBO;
import online.longlian.app.pojo.vo.app.ProjectDetailInfoVO;
import online.longlian.app.pojo.vo.app.ProjectInfoVO;
import online.longlian.app.pojo.vo.app.ProjectMaintainerListVO;
import online.longlian.app.pojo.vo.app.ProjectMaintainerVO;
import online.longlian.app.pojo.vo.app.ProjectTypeInfoVO;
import online.longlian.app.pojo.vo.app.ProjectWorkflowPresetVO;
import online.longlian.app.pojo.vo.common.PageResultVO;
import online.longlian.app.pojo.vo.common.ProjectTypeCustomFieldVO;
import online.longlian.app.service.project.ProjectMaintainerService;
import online.longlian.app.service.project.ProjectService;
import online.longlian.app.service.project.ProjectWorkflowPresetService;
import org.springframework.beans.BeanUtils;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@Tag(name = "企划接口", description = "企划相关接口")
@RequestMapping("/app/projects")
@RequiredArgsConstructor
@RestController
public class ProjectController {

    private final ProjectService projectService;
    private final ProjectMaintainerService projectMaintainerService;
    private final ProjectWorkflowPresetService projectWorkflowPresetService;
    private final DeletionRequestService deletionRequestService;

    @Operation(summary = "分页查询企划列表", description = "支持关键词搜索、类型筛选、排序，仅返回启用状态企划")
    @GetMapping("")
    @ResponseMessage("查询成功")
    public PageResultVO<ProjectInfoVO> getProjectList(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @ModelAttribute @Valid ProjectListDTO projectListDTO) {
        PageResultBO<ProjectListResultBO> resultBO = projectService.getProjectList(
                ProjectListParamsBO.builder()
                        .orgId(sessionContext.orgId())
                        .keyword(projectListDTO.getKeyword())
                        .projectType(projectListDTO.getProjectType())
                        .sortByTime(projectListDTO.getSortByTime())
                        .orderDir(projectListDTO.getOrderDir())
                        .page(new PageParamsBO(projectListDTO.getPageNum(), projectListDTO.getPageSize()))
                        .pageOffset(projectListDTO.getOffset())
                        .build());

        List<ProjectInfoVO> voList = resultBO.getList().stream().map(bo -> {
            ProjectInfoVO vo = new ProjectInfoVO();
            BeanUtils.copyProperties(bo, vo);
            return vo;
        }).toList();

        return new PageResultVO<>(voList, resultBO.getTotal());
    }

    @Operation(
        summary = "获取企划详情",
        description = """
                返回企划详细信息、进度统计及当前用户权限标记。
                isCreator 表示创建者身份；isLeader 表示当前企划负责人身份；canManage 表示可执行负责人操作（负责人或本组织启用中的所有者、管理员）。
                删除企划在有项目时仍须提交审核。加入、退出工坊按负责人身份处理。
                """
    )
    @Parameter(name = "projectId", description = "企划ID")
    @GetMapping("/{projectId}")
    @ResponseMessage("查询成功")
    public ProjectDetailInfoVO getProjectDetail(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
                                                 @PathVariable Long projectId) {
        ProjectDetailResultBO resultBO = projectService.getProjectDetail(
                projectId, sessionContext.userId(), sessionContext.orgId());
        ProjectDetailInfoVO vo = new ProjectDetailInfoVO();
        BeanUtils.copyProperties(resultBO, vo);
        return vo;
    }

    @Operation(summary = "分页查询企划当前成员", description = "仅返回未退出成员，按用户 ID 升序。completedCount 是当前仍有效的提交所对应的任务数，同一任务只计一次；lastSubmittedAt 是这些提交里最晚的时间。已打回或已重置的提交不计入。建议 pageSize=12")
    @GetMapping("/{projectId}/members")
    @ResponseMessage("查询成功")
    public PageResultVO<ProjectMemberVO> getProjectMembers(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long projectId,
            @ModelAttribute @Valid PageRequestDTO page) {
        PageResultBO<ProjectMemberResultBO> result = projectService.getProjectMembers(ProjectMemberListParamsBO.builder()
                .projectId(projectId)
                .orgId(sessionContext.orgId())
                .page(new PageParamsBO(page.getPageNum(), page.getPageSize()))
                .build());
        return new PageResultVO<>(result.getList().stream().map(member -> {
            ProjectMemberVO vo = new ProjectMemberVO();
            BeanUtils.copyProperties(member, vo);
            return vo;
        }).toList(), result.getTotal());
    }

    @Operation(summary = "获取企划类型列表", description = "仅返回启用状态的类型，按优先级降序，同优先级按 ID 升序；优先级不影响其他列表排序")
    @GetMapping("/types")
    @ResponseMessage("查询成功")
    public List<ProjectTypeInfoVO> getProjectTypes(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext) {
        List<ProjectTypeInfoResultBO> resultBOList = projectService.getProjectTypes(sessionContext.orgId());
        return resultBOList.stream().map(bo -> {
            ProjectTypeInfoVO projectTypeInfoVO = new ProjectTypeInfoVO();
            BeanUtils.copyProperties(bo, projectTypeInfoVO, "customFields");
            projectTypeInfoVO.setCustomFields(bo.getCustomFields().stream().map(fieldBO -> {
                ProjectTypeCustomFieldVO fieldVO = new ProjectTypeCustomFieldVO();
                BeanUtils.copyProperties(fieldBO, fieldVO);
                return fieldVO;
            }).toList());
            return projectTypeInfoVO;
        }).toList();
    }

    @Operation(summary = "创建企划", description = "创建后自动加入当前用户的个人工坊")
    @PostMapping("")
    @ResponseMessage("创建成功")
    public void createProject(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
                               @RequestBody @Valid ProjectCreateDTO projectCreateDTO) {
        projectService.createProject(
                ProjectCreateParamsBO.builder()
                        .orgId(sessionContext.orgId())
                        .creatorId(sessionContext.userId())
                        .title(projectCreateDTO.getTitle())
                        .alias(projectCreateDTO.getAlias())
                        .typeId(projectCreateDTO.getTypeId())
                        .metadata(projectCreateDTO.getMetadata())
                        .description(projectCreateDTO.getDescription())
                        .coverFileId(projectCreateDTO.getCoverFileId())
                        .thumbnailFileId(projectCreateDTO.getThumbnailFileId())
                        .build());
    }

    @Operation(summary = "编辑企划")
    @Parameter(name = "projectId", description = "企划ID")
    @PutMapping("/{projectId}")
    @ResponseMessage("修改成功")
    public void updateProject(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
                               @PathVariable Long projectId,
                               @RequestBody @Valid ProjectUpdateDTO projectUpdateDTO) {
        projectService.updateProject(
                ProjectUpdateParamsBO.builder()
                        .projectId(projectId)
                        .orgId(sessionContext.orgId())
                        .userId(sessionContext.userId())
                        .title(projectUpdateDTO.getTitle())
                        .alias(projectUpdateDTO.getAlias())
                        .metadata(projectUpdateDTO.getMetadata())
                        .typeId(projectUpdateDTO.getTypeId())
                        .description(projectUpdateDTO.getDescription())
                        .coverFileId(projectUpdateDTO.getCoverFileId())
                        .thumbnailFileId(projectUpdateDTO.getThumbnailFileId())
                        .status(projectUpdateDTO.getStatus())
                        .build());
    }

    @Operation(summary = "转移企划负责人", description = "仅当前企划负责人或具备企划代管权限的成员可将负责人身份转移给本组织启用中的其他成员，并自动将其加入工坊；原负责人不保留维护者权限")
    @Parameter(name = "projectId", description = "企划ID")
    @PutMapping("/{projectId}/leader")
    @ResponseMessage("转移成功")
    public void transferLeader(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
                               @PathVariable Long projectId,
                               @RequestBody @Valid ProjectTransferLeaderDTO dto) {
        projectService.transferLeader(ProjectTransferLeaderParamsBO.builder()
                .projectId(projectId)
                .orgId(sessionContext.orgId())
                .operatorId(sessionContext.userId())
                .newLeaderId(dto.getLeaderId())
                .build());
    }

    @Operation(summary = "获取企划维护者列表", description = "返回当前企划启用中的维护者列表及数量上限（10人）")
    @Parameter(name = "projectId", description = "企划ID")
    @GetMapping("/{projectId}/maintainers")
    @ResponseMessage("查询成功")
    public ProjectMaintainerListVO listMaintainers(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
                                                   @PathVariable Long projectId) {
        ProjectMaintainerListResultBO result = projectMaintainerService.listMaintainers(projectId, sessionContext.orgId());
        List<ProjectMaintainerVO> items = result.list().stream()
                .map(item -> new ProjectMaintainerVO(item.userId(), item.nickname(), item.avatarUrl(), item.createdAt()))
                .toList();
        return new ProjectMaintainerListVO(items, result.maxCount());
    }

    @Operation(summary = "添加企划维护者", description = "仅企划负责人或具备企划代管权限的成员可添加，最多 10 人；任命后自动加入企划工坊并发送站内通知")
    @Parameter(name = "projectId", description = "企划ID")
    @PostMapping("/{projectId}/maintainers")
    @ResponseMessage("添加成功")
    public void addMaintainer(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
                              @PathVariable Long projectId,
                              @RequestBody @Valid ProjectMaintainerAddDTO dto) {
        projectMaintainerService.addMaintainer(ProjectMaintainerMutationParamsBO.builder()
                .projectId(projectId)
                .orgId(sessionContext.orgId())
                .operatorId(sessionContext.userId())
                .targetUserId(dto.getUserId())
                .allowAdminOverride(true)
                .build());
    }

    @Operation(summary = "移除企划维护者", description = "仅企划负责人或具备企划代管权限的成员可移除，移除后发送站内通知")
    @Parameter(name = "projectId", description = "企划ID")
    @Parameter(name = "userId", description = "维护者用户ID")
    @DeleteMapping("/{projectId}/maintainers/{userId}")
    @ResponseMessage("移除成功")
    public void removeMaintainer(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
                                 @PathVariable Long projectId,
                                 @PathVariable Long userId) {
        projectMaintainerService.removeMaintainer(ProjectMaintainerMutationParamsBO.builder()
                .projectId(projectId)
                .orgId(sessionContext.orgId())
                .operatorId(sessionContext.userId())
                .targetUserId(userId)
                .allowAdminOverride(true)
                .build());
    }

    @Operation(summary = "删除企划", description = "仅企划负责人可删除。企划下仍有项目时请改为提交删除申请")
    @Parameter(name = "projectId", description = "企划ID")
    @DeleteMapping("/{projectId}")
    @ResponseMessage("删除成功")
    public void deleteProject(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
                               @PathVariable Long projectId) {
        projectService.deleteProject(ProjectDeleteParamsBO.builder()
                .projectId(projectId)
                .userId(sessionContext.userId())
                .orgId(sessionContext.orgId())
                .build());
    }

    @Operation(summary = "提交企划删除申请", description = "企划下已有项目时，由企划负责人填写原因后提交，组织管理员审核通过后软删除")
    @Parameter(name = "projectId", description = "企划ID")
    @PostMapping("/{projectId}/deletion-requests")
    @ResponseMessage("已提交删除申请")
    public void createProjectDeletionRequest(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long projectId,
            @RequestBody @Valid DeletionReasonDTO reasonDTO) {
        deletionRequestService.createProjectRequest(
                projectId, sessionContext.userId(), sessionContext.orgId(), reasonDTO.getReason());
    }

    @Operation(
            summary = "添加企划到工坊",
            description = "将指定企划加入当前用户的个人工坊，已添加则幂等返回成功"
    )
    @Parameter(name = "projectId", description = "企划ID")
    @PostMapping("/{projectId}/workshop")
    @ResponseMessage("已添加到工坊")
    public void addToWorkshop(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
                               @PathVariable Long projectId) {
        projectService.addToWorkshop(
                ProjectWorkshopAddParamsBO.builder()
                        .projectId(projectId)
                        .userId(sessionContext.userId())
                        .orgId(sessionContext.orgId())
                        .build());
    }

    @Operation(
            summary = "从工坊移除企划",
            description = "将指定企划从当前用户的个人工坊中移除。企划负责人不能退出自己的企划"
    )
    @Parameter(name = "projectId", description = "企划ID")
    @DeleteMapping("/{projectId}/workshop")
    @ResponseMessage("已从工坊移除")
    public void removeFromWorkshop(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
                                    @PathVariable Long projectId) {
        projectService.removeFromWorkshop(
                ProjectWorkshopRemoveParamsBO.builder()
                        .projectId(projectId)
                        .userId(sessionContext.userId())
                        .orgId(sessionContext.orgId())
                        .build());
    }

    @Operation(
            summary = "获取企划默认流程与固定分工",
            description = "仅企划负责人及具备企划代管权限的用户可读取；工作流模板、原子任务或组员被禁用时按未设置过滤返回"
    )
    @Parameter(name = "projectId", description = "企划ID")
    @GetMapping("/{projectId}/workflow-preset")
    @ResponseMessage("查询成功")
    public ProjectWorkflowPresetVO getWorkflowPreset(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long projectId) {
        ProjectWorkflowPresetResultBO result = projectWorkflowPresetService.getPreset(
                ProjectWorkflowPresetQueryParamsBO.builder()
                        .projectId(projectId)
                        .orgId(sessionContext.orgId())
                        .viewerUserId(sessionContext.userId())
                        .allowAdminOverride(true)
                        .build());
        return ProjectWorkflowPresetVO.builder()
                .defaultTaskTemplateId(result.getDefaultTaskTemplateId())
                .defaultTaskTemplateName(result.getDefaultTaskTemplateName())
                .templateUsable(result.isTemplateUsable())
                .assignees(result.getAssignees().stream()
                        .map(item -> ProjectWorkflowPresetVO.ProjectTaskAssigneeVO.builder()
                                .baseTaskId(item.getBaseTaskId())
                                .baseTaskName(item.getBaseTaskName())
                                .baseTaskIcon(item.getBaseTaskIcon())
                                .userId(item.getUserId())
                                .nickname(item.getNickname())
                                .avatarUrl(item.getAvatarUrl())
                                .build())
                        .toList())
                .build();
    }

    @Operation(
            summary = "设置企划默认流程与固定分工",
            description = "仅企划负责人及具备企划代管权限的用户可设置；全量覆盖企划默认流程模板与原子任务固定组员"
    )
    @Parameter(name = "projectId", description = "企划ID")
    @PutMapping("/{projectId}/workflow-preset")
    @ResponseMessage("保存成功")
    public void updateWorkflowPreset(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long projectId,
            @RequestBody @Valid ProjectWorkflowPresetUpdateDTO dto) {
        projectWorkflowPresetService.updatePreset(
                ProjectWorkflowPresetUpdateParamsBO.builder()
                        .projectId(projectId)
                        .orgId(sessionContext.orgId())
                        .operatorId(sessionContext.userId())
                        .allowAdminOverride(true)
                        .defaultTaskTemplateId(dto.getDefaultTaskTemplateId())
                        .assignees(dto.getAssignees().stream()
                                .map(item -> ProjectWorkflowPresetUpdateParamsBO.TaskAssigneeParamsBO.builder()
                                        .baseTaskId(item.getBaseTaskId())
                                        .userId(item.getUserId())
                                        .build())
                                .toList())
                        .build());
    }
}
