package online.longlian.app.controller.orgadmin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.annotation.RequireOrgPermission;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.enumeration.OrgPermission;
import online.longlian.app.common.enumeration.OrganizationDeclaration;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.BaseTaskResultBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.MemberListQueryBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.MemberPageResultBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.OverviewQueryBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.SummaryResultBO;
import online.longlian.app.pojo.dto.orgadmin.OrgOverviewMemberListDTO;
import online.longlian.app.pojo.vo.orgadmin.OrgOverviewBaseTaskVO;
import online.longlian.app.pojo.vo.orgadmin.OrgOverviewMemberLoadCountsVO;
import online.longlian.app.pojo.vo.orgadmin.OrgOverviewMemberPageVO;
import online.longlian.app.pojo.vo.orgadmin.OrgOverviewMemberTaskCountVO;
import online.longlian.app.pojo.vo.orgadmin.OrgOverviewMemberVO;
import online.longlian.app.pojo.vo.orgadmin.OrgOverviewOptionVO;
import online.longlian.app.pojo.vo.orgadmin.OrgOverviewSummaryVO;
import online.longlian.app.pojo.vo.orgadmin.OrgOverviewTrendPointVO;
import online.longlian.app.usecase.overview.OrgOverviewUseCase;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@Tag(name = "组织协作概况", description = "仅限具备协作概况权限的组织管理者查看整体进展、各环节情况与成员当前在手状态")
@RestController
@RequestMapping("/orgadmin/overview")
@RequiredArgsConstructor
@RequireOrgPermission(OrgPermission.OVERVIEW)
public class OrgOverviewController {

    private final OrgOverviewUseCase orgOverviewUseCase;

    @Operation(
            summary = "查询组织协作概况摘要与走势",
            description = "未传日期时默认查询当年（1月1日至今）；支持按企划类型筛选，走势图按区间跨度自动切换分桶粒度"
    )
    @GetMapping("/summary")
    @ResponseMessage("查询成功")
    public OrgOverviewSummaryVO getSummary(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @Parameter(description = "开始日期（yyyy-MM-dd）")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "结束日期（yyyy-MM-dd）")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @Parameter(description = "企划类型ID")
            @RequestParam(required = false) Long typeId) {
        SummaryResultBO bo = orgOverviewUseCase.getSummary(
                new OverviewQueryBO(sessionContext.orgId(), startDate, endDate, typeId));
        return OrgOverviewSummaryVO.builder()
                .startDate(bo.startDate().toString())
                .endDate(bo.endDate().toString())
                .days(bo.days())
                .completedItemCount(bo.completedItemCount())
                .createdItemCount(bo.createdItemCount())
                .avgItemCompletionDays(bo.avgItemCompletionDays())
                .completedTaskCount(bo.completedTaskCount())
                .touchedProjectCount(bo.touchedProjectCount())
                .firstPassRate(bo.firstPassRate())
                .unclaimedSlotCount(bo.unclaimedSlotCount())
                .staleOver7DaysCount(bo.staleOver7DaysCount())
                .activeMemberCount(bo.activeMemberCount())
                .enabledMemberCount(bo.enabledMemberCount())
                .trend(bo.trend().stream()
                        .map(point -> OrgOverviewTrendPointVO.builder()
                                .label(point.label())
                                .startDate(point.startDate().toString())
                                .endDate(point.endDate().toString())
                                .completedTaskCount(point.completedTaskCount())
                                .createdItemCount(point.createdItemCount())
                                .completedItemCount(point.completedItemCount())
                                .build())
                        .toList())
                .projectTypes(bo.projectTypes().stream()
                        .map(opt -> OrgOverviewOptionVO.builder()
                                .id(opt.getId())
                                .name(opt.getName())
                                .build())
                        .toList())
                .build();
    }

    @Operation(
            summary = "查询组织各环节（任务定义）供需与用时",
            description = "返回启用任务定义的当前待接取与在手快照、本期参与人数、完成数、中位用时（扣除等前置时间）与一次完成比例"
    )
    @GetMapping("/base-tasks")
    @ResponseMessage("查询成功")
    public List<OrgOverviewBaseTaskVO> listBaseTasks(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @Parameter(description = "开始日期（yyyy-MM-dd）")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "结束日期（yyyy-MM-dd）")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @Parameter(description = "企划类型ID")
            @RequestParam(required = false) Long typeId) {
        List<BaseTaskResultBO> list = orgOverviewUseCase.listBaseTasks(
                new OverviewQueryBO(sessionContext.orgId(), startDate, endDate, typeId));
        return list.stream()
                .map(bo -> OrgOverviewBaseTaskVO.builder()
                        .baseTaskId(bo.baseTaskId())
                        .name(bo.name())
                        .icon(bo.icon())
                        .unclaimedCount(bo.unclaimedCount())
                        .inProgressCount(bo.inProgressCount())
                        .activeMemberCount(bo.activeMemberCount())
                        .holdingMemberCount(bo.holdingMemberCount())
                        .completedCount(bo.completedCount())
                        .medianDurationDays(bo.medianDurationDays())
                        .firstPassRate(bo.firstPassRate())
                        .singleContributor(bo.singleContributor())
                        .build())
                .toList();
    }

    @Operation(
            summary = "分页查询组织成员在手情况与本期完成",
            description = "仅统计启用成员，支持按在手状态、任务定义、关键词筛选与排序"
    )
    @PostMapping("/members")
    @ResponseMessage("查询成功")
    public OrgOverviewMemberPageVO listMembers(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @RequestBody @Valid OrgOverviewMemberListDTO dto) {
        MemberPageResultBO bo = orgOverviewUseCase.listMembers(new MemberListQueryBO(
                sessionContext.orgId(),
                dto.getStartDate(),
                dto.getEndDate(),
                dto.getTypeId(),
                dto.getBaseTaskId(),
                dto.getLoadState(),
                dto.getKeyword(),
                dto.getSortBy(),
                new PageParamsBO(dto.getPageNum(), dto.getPageSize())));
        return OrgOverviewMemberPageVO.builder()
                .counts(OrgOverviewMemberLoadCountsVO.builder()
                        .allCount(bo.counts().allCount())
                        .submittableCount(bo.counts().submittableCount())
                        .waitingOnlyCount(bo.counts().waitingOnlyCount())
                        .idleCount(bo.counts().idleCount())
                        .build())
                .total(bo.total())
                .list(bo.list().stream()
                        .map(member -> OrgOverviewMemberVO.builder()
                                .memberId(member.memberId())
                                .userId(member.userId())
                                .nickname(member.nickname())
                                .username(member.username())
                                .avatarUrl(member.avatarUrl())
                                .submittableCount(member.submittableCount())
                                .waitingCount(member.waitingCount())
                                .totalClaimedCount(member.totalClaimedCount())
                                .maxStaleDays(member.maxStaleDays())
                                .fixedAssignmentCount(member.fixedAssignmentCount())
                                .periodCompletedCount(member.periodCompletedCount())
                                .taskBreakdown(member.taskBreakdown().stream()
                                        .map(item -> OrgOverviewMemberTaskCountVO.builder()
                                                .baseTaskId(item.baseTaskId())
                                                .baseTaskName(item.baseTaskName())
                                                .count(item.count())
                                                .build())
                                        .toList())
                                .lastSubmittedAt(member.lastSubmittedAt())
                                .build())
                        .toList())
                .build();
    }
}
