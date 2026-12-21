package online.longlian.app.controller.open;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.enumeration.WorkshopBlockerScope;
import online.longlian.app.common.enumeration.WorkshopBlockerSortBy;
import online.longlian.app.common.enumeration.WorkshopBlockerType;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerItemResultBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerListParamsBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerPageResultBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerProjectResultBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerSlotResultBO;
import online.longlian.app.pojo.dto.open.OpenProjectListDTO;
import online.longlian.app.pojo.dto.open.OpenWorkshopBlockerListDTO;
import online.longlian.app.pojo.dto.open.OpenWorkshopProjectListDTO;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import online.longlian.app.pojo.vo.open.OpenProjectVO;
import online.longlian.app.pojo.vo.open.OpenWorkshopBlockerPageVO;
import online.longlian.app.usecase.workshop.WorkshopBlockerService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 开放面个人工坊查询：阻塞追踪（默认查询当前密钥用户担任负责人的企划，具备企划代管权限时可切换全组织视角）与个人工坊企划列表。
 */
@RequiredArgsConstructor
@Tag(name = "开放接口-个人工坊", description = "密钥认证的个人工坊企划列表与阻塞追踪")
@SecurityRequirement(name = "XApiKey")
@RequestMapping("/open/v1/workshop")
@RestController
public class OpenWorkshopController {

    private final WorkshopBlockerService workshopBlockerService;
    private final OpenProjectService openProjectService;

    @Operation(summary = "查询工坊阻塞追踪",
            description = "按企划分组返回进行中项目的当前阶段阻塞点（无人接取、已接取未提交、待标记完成）及四项汇总；"
                    + "默认查询当前密钥用户担任负责人的启用企划（scope=MINE），具备企划代管权限的成员可传 scope=ORG 巡检全组织阻塞")
    @GetMapping("/blockers")
    public OpenWorkshopBlockerPageVO listWorkshopBlockers(
            @AuthenticationPrincipal OpenApiPrincipal principal,
            @Valid OpenWorkshopBlockerListDTO dto) {
        WorkshopBlockerPageResultBO result = workshopBlockerService.getWorkshopBlockers(
                WorkshopBlockerListParamsBO.builder()
                        .userId(principal.userId())
                        .orgId(principal.orgId())
                        .scope(dto.getScope() == null ? WorkshopBlockerScope.MINE : dto.getScope())
                        .blockerType(dto.getBlockerType() == null ? WorkshopBlockerType.ALL : dto.getBlockerType())
                        .minStaleDays(dto.getMinStaleDays() == null ? 0 : dto.getMinStaleDays())
                        .onlyRejected(Boolean.TRUE.equals(dto.getOnlyRejected()))
                        .typeId(dto.getTypeId())
                        .assigneeId(dto.getAssigneeId())
                        .keyword(dto.getKeyword())
                        .sortBy(dto.getSortBy() == null ? WorkshopBlockerSortBy.STALE_DESC : dto.getSortBy())
                        .page(new PageParamsBO(
                                dto.getPageNum() == null ? 1 : dto.getPageNum(),
                                dto.getPageSize() == null ? 20 : dto.getPageSize()))
                        .build());

        OpenWorkshopBlockerPageVO.SummaryVO summary = new OpenWorkshopBlockerPageVO.SummaryVO(
                result.summary().allItemCount(),
                result.summary().unclaimedItemCount(),
                result.summary().claimedStaleItemCount(),
                result.summary().readyToCompleteItemCount());
        return OpenWorkshopBlockerPageVO.builder()
                .canViewOrg(result.canViewOrg())
                .summary(summary)
                .total(result.total())
                .list(result.list().stream().map(this::toProjectVO).toList())
                .build();
    }

    @Operation(summary = "查询当前用户个人工坊中的企划游标列表",
            description = "返回当前密钥用户在当前组织内加入个人工坊的启用企划列表，支持关键词、状态、类型、仅看我负责及 updatedSince 增量游标翻页")
    @GetMapping("/projects")
    public OpenPageVO<OpenProjectVO> listWorkshopProjects(
            @AuthenticationPrincipal OpenApiPrincipal principal,
            @Valid OpenWorkshopProjectListDTO dto) {
        OpenProjectListDTO delegate = new OpenProjectListDTO();
        delegate.setKeyword(dto.getKeyword());
        delegate.setStatus(dto.getStatus());
        delegate.setTypeId(dto.getTypeId());
        delegate.setOnlyLeader(dto.getOnlyLeader());
        delegate.setInWorkshop(true);
        delegate.setLimit(dto.getLimit());
        delegate.setCursor(dto.getCursor());
        delegate.setUpdatedSince(dto.getUpdatedSince());
        return openProjectService.listProjects(principal.userId(), principal.orgId(), delegate);
    }

    private OpenWorkshopBlockerPageVO.ProjectVO toProjectVO(WorkshopBlockerProjectResultBO bo) {
        return OpenWorkshopBlockerPageVO.ProjectVO.builder()
                .projectId(bo.projectId())
                .title(bo.title())
                .typeName(bo.typeName())
                .thumbnailUrl(bo.thumbnailUrl())
                .leaderId(bo.leaderId())
                .leaderNickname(bo.leaderNickname())
                .mine(bo.mine())
                .maxStaleHours(bo.maxStaleHours())
                .maxStaleDays(bo.maxStaleDays())
                .items(bo.items().stream().map(this::toItemVO).toList())
                .build();
    }

    private OpenWorkshopBlockerPageVO.ItemVO toItemVO(WorkshopBlockerItemResultBO bo) {
        return OpenWorkshopBlockerPageVO.ItemVO.builder()
                .itemId(bo.itemId())
                .itemTitle(bo.itemTitle())
                .stageIndex(bo.stageIndex())
                .stageTotal(bo.stageTotal())
                .stageCompletedCount(bo.stageCompletedCount())
                .stageNodeCount(bo.stageNodeCount())
                .allCompleted(bo.allCompleted())
                .maxStaleHours(bo.maxStaleHours())
                .maxStaleDays(bo.maxStaleDays())
                .slots(bo.slots().stream().map(this::toSlotVO).toList())
                .build();
    }

    private OpenWorkshopBlockerPageVO.SlotVO toSlotVO(WorkshopBlockerSlotResultBO bo) {
        return OpenWorkshopBlockerPageVO.SlotVO.builder()
                .instanceId(bo.instanceId())
                .kind(bo.kind())
                .nodeName(bo.nodeName())
                .slotIndex(bo.slotIndex())
                .slotTotal(bo.slotTotal())
                .serialStep(bo.serialStep())
                .assigneeId(bo.assigneeId())
                .assigneeNickname(bo.assigneeNickname())
                .blockedSince(bo.blockedSince())
                .staleHours(bo.staleHours())
                .staleDays(bo.staleDays())
                .wasRejected(bo.wasRejected())
                .draftUpdatedAt(bo.draftUpdatedAt())
                .build();
    }
}
