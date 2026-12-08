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
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.project.workshop.WorkshopProjectInfoResultBO;
import online.longlian.app.pojo.bo.project.workshop.WorkshopTaskTemplateNodeResultBO;
import online.longlian.app.pojo.bo.project.workshop.WorkshopTaskTemplateResultBO;
import online.longlian.app.pojo.bo.project.workshop.WorkshopListParamsBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerItemResultBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerListParamsBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerPageResultBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerProjectResultBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerSlotResultBO;
import online.longlian.app.pojo.bo.workflow.template.option.WorkshopTaskTemplateCreateParamsBO;
import online.longlian.app.pojo.bo.workflow.template.option.WorkshopTaskTemplateListParamsBO;
import online.longlian.app.pojo.bo.workflow.template.option.WorkshopTaskTemplateNodeCreateParamsBO;
import online.longlian.app.pojo.bo.workflow.template.option.WorkshopTaskTemplateUpdateParamsBO;
import online.longlian.app.pojo.dto.app.WorkshopBlockerListDTO;
import online.longlian.app.pojo.dto.app.WorkshopListDTO;
import online.longlian.app.pojo.dto.app.WorkshopTaskTemplateCreateDTO;
import online.longlian.app.pojo.dto.app.WorkshopTaskTemplateDTO;
import online.longlian.app.pojo.vo.app.WorkshopBlockerItemVO;
import online.longlian.app.pojo.vo.app.WorkshopBlockerPageVO;
import online.longlian.app.pojo.vo.app.WorkshopBlockerProjectVO;
import online.longlian.app.pojo.vo.app.WorkshopBlockerSlotVO;
import online.longlian.app.pojo.vo.app.WorkshopBlockerSummaryVO;
import online.longlian.app.pojo.vo.app.WorkshopProjectInfoVO;
import online.longlian.app.pojo.vo.app.WorkshopTaskTemplateNodeVO;
import online.longlian.app.pojo.vo.app.WorkshopTaskTemplateVO;
import online.longlian.app.pojo.vo.common.PageResultVO;
import online.longlian.app.usecase.workshop.ProjectWorkshopService;
import online.longlian.app.usecase.workshop.WorkshopBlockerService;
import org.springframework.beans.BeanUtils;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@Tag(name = "工坊接口", description = "用户个人工坊：企划列表、任务流模板列表与创建")
@RequestMapping("/app/workshop")
@RestController
@RequiredArgsConstructor
public class ProjectWorkshopController {

    private final ProjectWorkshopService projectWorkshopService;
    private final WorkshopBlockerService workshopBlockerService;

    @Operation(
        summary = "分页查询工坊企划列表",
        description = "查询当前用户工坊中的企划列表，支持标题模糊搜索、类型筛选、仅看我创建，以及最近提交、最新创建、最早创建排序，默认最近提交。"
    )
    @PostMapping("/list")
    @ResponseMessage("查询成功")
    public PageResultVO<WorkshopProjectInfoVO> getMyWorkshopList(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @RequestBody @Valid WorkshopListDTO workshopListDTO) {
        PageResultBO<WorkshopProjectInfoResultBO> resultBO = projectWorkshopService.getMyWorkshopList(
                WorkshopListParamsBO.builder()
                        .userId(sessionContext.userId())
                        .orgId(sessionContext.orgId())
                        .keyword(workshopListDTO.getKeyword())
                        .projectType(workshopListDTO.getProjectType())
                        .isMyCreated(workshopListDTO.getIsMyCreated())
                        .sortBy(workshopListDTO.getSortBy())
                        .page(new PageParamsBO(workshopListDTO.getPageNum(), workshopListDTO.getPageSize()))
                        .build());

        List<WorkshopProjectInfoVO> projectInfoVOList = resultBO.getList().stream().map(bo -> {
            WorkshopProjectInfoVO projectInfoVO = new WorkshopProjectInfoVO();
            BeanUtils.copyProperties(bo, projectInfoVO);
            return projectInfoVO;
        }).toList();
        return new PageResultVO<>(projectInfoVOList, resultBO.getTotal());
    }

    @Operation(
            summary = "分页查询工坊任务流模板列表",
            description = "查询当前用户工坊中的任务流模板（组织通用模板+我的个人模板），支持模板名称模糊搜索、仅看我创建，默认按创建时间倒序。"
    )
    @PostMapping("/task-template/list")
    @ResponseMessage("查询成功")
    public PageResultVO<WorkshopTaskTemplateVO> getWorkshopTaskTemplateList(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @RequestBody @Valid WorkshopTaskTemplateDTO workshopTaskTemplateDTO) {
        PageResultBO<WorkshopTaskTemplateResultBO> resultBO = projectWorkshopService.getWorkshopTaskTemplateList(
                WorkshopTaskTemplateListParamsBO.builder()
                        .orgId(sessionContext.orgId())
                        .userId(sessionContext.userId())
                        .keyword(workshopTaskTemplateDTO.getKeyword())
                        .isMyCreated(workshopTaskTemplateDTO.getIsMyCreated())
                        .page(new PageParamsBO(workshopTaskTemplateDTO.getPageNum(), workshopTaskTemplateDTO.getPageSize()))
                        .build());

        List<WorkshopTaskTemplateVO> templateVOList = resultBO.getList().stream().map(bo -> {
            WorkshopTaskTemplateVO templateVO = new WorkshopTaskTemplateVO();
            BeanUtils.copyProperties(bo, templateVO, "nodes");
            templateVO.setNodes(bo.getNodes().stream().map(nodeBO -> {
                WorkshopTaskTemplateNodeVO nodeVO = new WorkshopTaskTemplateNodeVO();
                BeanUtils.copyProperties(nodeBO, nodeVO);
                return nodeVO;
            }).toList());
            return templateVO;
        }).toList();
        return new PageResultVO<>(templateVOList, resultBO.getTotal());
    }

    @Operation(
            summary = "创建工坊个人任务流模板",
            description = "用户在可视化编辑器中搭建节点结构后保存为个人任务流模板，scope 固定为 PERSONAL。"
    )
    @PostMapping("/task-template")
    @ResponseMessage("创建成功")
    public void createWorkshopTaskTemplate(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @RequestBody @Valid WorkshopTaskTemplateCreateDTO workshopTaskTemplateCreateDTO) {
        List<WorkshopTaskTemplateNodeCreateParamsBO> nodeBOs = workshopTaskTemplateCreateDTO.getNodes().stream()
                .map(nodeDTO -> WorkshopTaskTemplateNodeCreateParamsBO.builder()
                        .baseTaskId(nodeDTO.getBaseTaskId())
                        .customName(nodeDTO.getCustomName())
                        .sort(nodeDTO.getSort())
                        .parallelSort(nodeDTO.getParallelSort())
                        .build())
                .toList();

        projectWorkshopService.createWorkshopTaskTemplate(
                WorkshopTaskTemplateCreateParamsBO.builder()
                        .orgId(sessionContext.orgId())
                        .creatorId(sessionContext.userId())
                        .name(workshopTaskTemplateCreateDTO.getName())
                        .description(workshopTaskTemplateCreateDTO.getDescription())
                        .nodes(nodeBOs)
                        .build());
    }

    @Operation(
            summary = "更新工坊个人任务流模板",
            description = "仅模板创建者可更新自己的个人模板（isMine=true 时前端展示更新按钮）。组织通用模板不可在此更新。"
    )
    @Parameter(name = "templateId", description = "任务流模板ID")
    @PutMapping("/task-template/{templateId}")
    @ResponseMessage("更新成功")
    public void updateWorkshopTaskTemplate(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long templateId,
            @RequestBody @Valid WorkshopTaskTemplateCreateDTO workshopTaskTemplateCreateDTO) {
        List<WorkshopTaskTemplateNodeCreateParamsBO> nodeBOs = workshopTaskTemplateCreateDTO.getNodes().stream()
                .map(nodeDTO -> WorkshopTaskTemplateNodeCreateParamsBO.builder()
                        .baseTaskId(nodeDTO.getBaseTaskId())
                        .customName(nodeDTO.getCustomName())
                        .sort(nodeDTO.getSort())
                        .parallelSort(nodeDTO.getParallelSort())
                        .build())
                .toList();

        projectWorkshopService.updateWorkshopTaskTemplate(
                WorkshopTaskTemplateUpdateParamsBO.builder()
                        .templateId(templateId)
                        .orgId(sessionContext.orgId())
                        .userId(sessionContext.userId())
                        .name(workshopTaskTemplateCreateDTO.getName())
                        .description(workshopTaskTemplateCreateDTO.getDescription())
                        .nodes(nodeBOs)
                        .build());
    }

    @Operation(
            summary = "分页查询工坊阻塞追踪列表",
            description = "按企划分组展示进行中项目的当前阶段阻塞点（无人接取、已接取未提交、待标记完成）。普通企划负责人仅可查看我负责的企划，具备企划代管权限的成员可切换全组织视角。"
    )
    @PostMapping("/blockers")
    @ResponseMessage("查询成功")
    public WorkshopBlockerPageVO getWorkshopBlockers(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @RequestBody @Valid WorkshopBlockerListDTO dto) {
        WorkshopBlockerPageResultBO result = workshopBlockerService.getWorkshopBlockers(
                WorkshopBlockerListParamsBO.builder()
                        .userId(sessionContext.userId())
                        .orgId(sessionContext.orgId())
                        .scope(dto.getScope())
                        .blockerType(dto.getBlockerType())
                        .minStaleDays(dto.getMinStaleDays())
                        .onlyRejected(dto.getOnlyRejected())
                        .projectType(dto.getProjectType())
                        .assigneeId(dto.getAssigneeId())
                        .keyword(dto.getKeyword())
                        .sortBy(dto.getSortBy())
                        .page(new PageParamsBO(dto.getPageNum(), dto.getPageSize()))
                        .build());

        WorkshopBlockerSummaryVO summaryVO = new WorkshopBlockerSummaryVO(
                result.summary().allItemCount(),
                result.summary().unclaimedItemCount(),
                result.summary().claimedStaleItemCount(),
                result.summary().readyToCompleteItemCount());
        List<WorkshopBlockerProjectVO> list = result.list().stream()
                .map(this::toBlockerProjectVO)
                .toList();
        return WorkshopBlockerPageVO.builder()
                .canViewOrg(result.canViewOrg())
                .summary(summaryVO)
                .total(result.total())
                .list(list)
                .build();
    }

    private WorkshopBlockerProjectVO toBlockerProjectVO(WorkshopBlockerProjectResultBO bo) {
        return WorkshopBlockerProjectVO.builder()
                .projectId(bo.projectId())
                .title(bo.title())
                .typeName(bo.typeName())
                .thumbnailUrl(bo.thumbnailUrl())
                .leaderId(bo.leaderId())
                .leaderNickname(bo.leaderNickname())
                .leaderAvatarUrl(bo.leaderAvatarUrl())
                .mine(bo.mine())
                .maxStaleHours(bo.maxStaleHours())
                .maxStaleDays(bo.maxStaleDays())
                .items(bo.items().stream().map(this::toBlockerItemVO).toList())
                .build();
    }

    private WorkshopBlockerItemVO toBlockerItemVO(WorkshopBlockerItemResultBO bo) {
        return WorkshopBlockerItemVO.builder()
                .itemId(bo.itemId())
                .itemTitle(bo.itemTitle())
                .stageIndex(bo.stageIndex())
                .stageTotal(bo.stageTotal())
                .stageCompletedCount(bo.stageCompletedCount())
                .stageNodeCount(bo.stageNodeCount())
                .allCompleted(bo.allCompleted())
                .maxStaleHours(bo.maxStaleHours())
                .maxStaleDays(bo.maxStaleDays())
                .slots(bo.slots().stream().map(this::toBlockerSlotVO).toList())
                .build();
    }

    private WorkshopBlockerSlotVO toBlockerSlotVO(WorkshopBlockerSlotResultBO bo) {
        return WorkshopBlockerSlotVO.builder()
                .instanceId(bo.instanceId())
                .kind(bo.kind())
                .nodeName(bo.nodeName())
                .slotIndex(bo.slotIndex())
                .slotTotal(bo.slotTotal())
                .serialStep(bo.serialStep())
                .assigneeId(bo.assigneeId())
                .assigneeNickname(bo.assigneeNickname())
                .assigneeAvatarUrl(bo.assigneeAvatarUrl())
                .blockedSince(bo.blockedSince())
                .staleHours(bo.staleHours())
                .staleDays(bo.staleDays())
                .wasRejected(bo.wasRejected())
                .draftUpdatedAt(bo.draftUpdatedAt())
                .build();
    }
}
