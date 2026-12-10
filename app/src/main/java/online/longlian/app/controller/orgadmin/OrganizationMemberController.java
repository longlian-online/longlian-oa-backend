package online.longlian.app.controller.orgadmin;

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
import online.longlian.app.pojo.bo.organization.member.OrgMemberChangeStatusParamsBO;
import online.longlian.app.pojo.bo.organization.member.OrgMemberChangeRoleParamsBO;
import online.longlian.app.pojo.bo.organization.member.OrgMemberInfoResultBO;
import online.longlian.app.pojo.bo.organization.member.OrgMemberListParamsBO;
import online.longlian.app.pojo.bo.organization.member.OrgAdminApplicationInfoResultBO;
import online.longlian.app.pojo.bo.organization.member.OrgAdminApplicationListParamsBO;
import online.longlian.app.pojo.bo.organization.member.OrgAdminGenerateJoinOrgInviteCodeParamsBO;
import online.longlian.app.pojo.bo.organization.member.OrgAdminGenerateJoinOrgInviteCodeResultBO;
import online.longlian.app.pojo.bo.organization.member.OrgAdminReviewApplicationParamsBO;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.organization.member.OrgMemberBaseTaskSubmitCountParamsBO;
import online.longlian.app.pojo.bo.organization.member.OrgMemberBaseTaskSubmitCountResultBO;
import online.longlian.app.pojo.bo.organization.member.OrgMemberClaimedTaskParamsBO;
import online.longlian.app.pojo.bo.organization.member.OrgMemberClaimedTaskResultBO;
import online.longlian.app.pojo.bo.organization.member.OrgAdminJoinInviteCodeListParamsBO;
import online.longlian.app.pojo.bo.organization.member.OrgAdminJoinInviteCodeResultBO;
import online.longlian.app.pojo.bo.organization.member.OrgAdminRevokeJoinInviteCodeParamsBO;
import online.longlian.app.pojo.dto.common.ChangeStatusDTO;
import online.longlian.app.pojo.dto.orgadmin.ApplicationListDTO;
import online.longlian.app.pojo.dto.orgadmin.ApplicationReviewDTO;
import online.longlian.app.pojo.dto.orgadmin.GenerateJoinInviteCodeDTO;
import online.longlian.app.pojo.dto.orgadmin.JoinInviteCodeListDTO;
import online.longlian.app.pojo.dto.orgadmin.OrgMemberListDTO;
import online.longlian.app.pojo.dto.orgadmin.OrgMemberChangeRoleDTO;
import online.longlian.app.pojo.vo.common.PageResultVO;
import online.longlian.app.pojo.vo.orgadmin.ApplicationInfoVO;
import online.longlian.app.pojo.vo.common.InviteCodeVO;
import online.longlian.app.pojo.vo.orgadmin.JoinInviteCodeVO;
import online.longlian.app.pojo.vo.orgadmin.OrgMemberBaseTaskSubmitCountVO;
import online.longlian.app.pojo.vo.orgadmin.OrgMemberBaseTaskSubmitCountItemVO;
import online.longlian.app.pojo.vo.orgadmin.OrgMemberClaimedTaskItemVO;
import online.longlian.app.pojo.vo.orgadmin.OrgMemberClaimedTaskVO;
import online.longlian.app.pojo.vo.orgadmin.OrgMemberInfoVO;
import online.longlian.app.service.organization.member.OrganizationMemberService;
import org.springframework.beans.BeanUtils;
import online.longlian.app.common.annotation.RequireOrgOwner;
import online.longlian.app.common.annotation.RequireOrgPermission;
import online.longlian.app.common.enumeration.OrgPermission;
import online.longlian.app.pojo.dto.orgadmin.OrgMemberAssignRolesDTO;
import online.longlian.app.pojo.vo.orgadmin.OrgRoleBriefVO;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@Tag(name = "组织成员管理", description = "组织成员管理：入组申请审核、组员列表、邀请")
@RequestMapping("/orgadmin/members")
@RestController
@RequiredArgsConstructor
@RequireOrgPermission(OrgPermission.MEMBERS)
public class OrganizationMemberController {

    private final OrganizationMemberService organizationMemberService;

    @Operation(
        summary = "分页查询待审核入组申请列表",
        description = "仅返回 status=PENDING(待审核) 的申请，默认按申请时间倒序"
    )
    @RequireOrgPermission(OrgPermission.APPLICATIONS)
    @PostMapping("/applications")
    @ResponseMessage("查询成功")
    public PageResultVO<ApplicationInfoVO> listApplications(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @RequestBody @Valid ApplicationListDTO applicationListDTO) {
        PageResultBO<OrgAdminApplicationInfoResultBO> resultBO = organizationMemberService.listApplications(
                OrgAdminApplicationListParamsBO.builder()
                        .orgId(sessionContext.orgId())
                        .keyword(applicationListDTO.getKeyword())
                        .startApplyTime(applicationListDTO.getStartApplyTime())
                        .endApplyTime(applicationListDTO.getEndApplyTime())
                        .orderDir(applicationListDTO.getOrderDir())
                        .page(new PageParamsBO(applicationListDTO.getPageNum(), applicationListDTO.getPageSize()))
                        .build()
        );

        List<ApplicationInfoVO> applicationInfoVOS = resultBO.getList().stream()
                .map(bo -> {
                    ApplicationInfoVO applicationInfoVO = new ApplicationInfoVO();
                    BeanUtils.copyProperties(bo, applicationInfoVO);
                    return applicationInfoVO;
                })
                .toList();
        return new PageResultVO<>(applicationInfoVOS, resultBO.getTotal());
    }

    @Operation(
        summary = "审核入组申请",
        description = "管理员对单条申请执行通过(APPROVED)或拒绝(REJECTED)操作"
    )
    @Parameter(name = "applicationId", description = "入组申请ID")
    @RequireOrgPermission(OrgPermission.APPLICATIONS)
    @PutMapping("/applications/{applicationId}/review")
    @ResponseMessage("审核完成")
    public void reviewApplication(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
                                   @PathVariable Long applicationId,
                                   @RequestBody @Valid ApplicationReviewDTO applicationReviewDTO) {
        organizationMemberService.reviewApplication(
                OrgAdminReviewApplicationParamsBO.builder()
                        .applicationId(applicationId)
                        .orgId(sessionContext.orgId())
                        .reviewerId(sessionContext.userId())
                        .applicationStatus(applicationReviewDTO.getApplicationStatus())
                        .reviewRemark(applicationReviewDTO.getReviewRemark())
                        .build()
        );
    }

    @Operation(
        summary = "分页查询组员列表",
        description = "仅返回已通过审核的成员，默认按入组时间、成员ID倒序；升序时两者均升序，保证数据未变更时跨页不重复、不遗漏"
    )
    @PostMapping("")
    @ResponseMessage("查询成功")
    public PageResultVO<OrgMemberInfoVO> listMembers(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @RequestBody @Valid OrgMemberListDTO orgMemberListDTO) {
        PageResultBO<OrgMemberInfoResultBO> resultBO = organizationMemberService.listMembers(
                OrgMemberListParamsBO.builder()
                        .orgId(sessionContext.orgId())
                        .keyword(orgMemberListDTO.getKeyword())
                        .startJoinedTime(orgMemberListDTO.getStartJoinedTime())
                        .endJoinedTime(orgMemberListDTO.getEndJoinedTime())
                        .orderDir(orgMemberListDTO.getOrderDir())
                        .page(new PageParamsBO(orgMemberListDTO.getPageNum(), orgMemberListDTO.getPageSize()))
                        .build()
        );

        List<OrgMemberInfoVO> memberInfoVOS = resultBO.getList().stream()
                .map(bo -> {
                    OrgMemberInfoVO orgMemberInfoVO = new OrgMemberInfoVO();
                    BeanUtils.copyProperties(bo, orgMemberInfoVO);
                    orgMemberInfoVO.setRoles(bo.getRoles().stream()
                            .map(r -> new OrgRoleBriefVO(r.id(), r.name()))
                            .toList());
                    return orgMemberInfoVO;
                })
                .toList();
        return new PageResultVO<>(memberInfoVOS, resultBO.getTotal());
    }

    @Operation(
        summary = "查询组员各原子任务提交数"
    )
    @Parameter(name = "memberId", description = "成员ID")
    @GetMapping("/{memberId}/base-tasks/submit-counts")
    @ResponseMessage("查询成功")
    public OrgMemberBaseTaskSubmitCountVO getMemberBaseTaskSubmitCounts(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long memberId) {
        OrgMemberBaseTaskSubmitCountResultBO resultBO = organizationMemberService.getMemberBaseTaskSubmitCounts(
                OrgMemberBaseTaskSubmitCountParamsBO.builder()
                        .memberId(memberId)
                        .orgId(sessionContext.orgId())
                        .build()
        );

        return OrgMemberBaseTaskSubmitCountVO.builder()
                .memberId(resultBO.getMemberId())
                .userId(resultBO.getUserId())
                .totalSubmitCount(resultBO.getTotalSubmitCount())
                .list(resultBO.getItems().stream()
                        .map(item -> OrgMemberBaseTaskSubmitCountItemVO.builder()
                                .baseTaskId(item.getBaseTaskId())
                                .baseTaskName(item.getBaseTaskName())
                                .submitCount(item.getSubmitCount())
                                .build())
                        .toList())
                .build();
    }

    @Operation(
            summary = "查询组员当前接取的任务",
            description = "按进行中（前置阶段已全部完成）和等待中（存在未完成前置阶段）拆分，返回全部任务与各分组数量"
    )
    @Parameter(name = "memberId", description = "成员ID")
    @RequireOrgPermission({OrgPermission.MEMBERS, OrgPermission.OVERVIEW})
    @GetMapping("/{memberId}/claimed-tasks")
    @ResponseMessage("查询成功")
    public OrgMemberClaimedTaskVO getMemberClaimedTasks(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long memberId) {
        OrgMemberClaimedTaskResultBO resultBO = organizationMemberService.getMemberClaimedTasks(
                OrgMemberClaimedTaskParamsBO.builder()
                        .memberId(memberId)
                        .orgId(sessionContext.orgId())
                        .build()
        );

        return OrgMemberClaimedTaskVO.builder()
                .memberId(resultBO.getMemberId())
                .userId(resultBO.getUserId())
                .totalCount(resultBO.getTotalCount())
                .submittableCount(resultBO.getSubmittableCount())
                .waitingCount(resultBO.getWaitingCount())
                .list(resultBO.getList().stream()
                        .map(task -> OrgMemberClaimedTaskItemVO.builder()
                                .instanceId(task.getInstanceId())
                                .itemId(task.getItemId())
                                .projectId(task.getProjectId())
                                .itemTitle(task.getItemTitle())
                                .projectName(task.getProjectName())
                                .nodeName(task.getNodeName())
                                .slotIndex(task.getSlotIndex())
                                .slotTotal(task.getSlotTotal())
                                .serialStep(task.getSerialStep())
                                .claimedAt(task.getClaimedAt())
                                .bucket(task.getBucket())
                                .waitingStageName(task.getWaitingStageName())
                                .waitingSlotIndex(task.getWaitingSlotIndex())
                                .waitingSlotTotal(task.getWaitingSlotTotal())
                                .waitingSerialStep(task.getWaitingSerialStep())
                                .build())
                        .toList())
                .build();
    }

    @Operation(
            summary = "启用/禁用组员",
            description = "仅限制成员访问当前组织，不改变用户全局账号状态。status: ENABLED-启用，DISABLED-禁用"
    )
    @PatchMapping("/{memberId}/status")
    @ResponseMessage("状态修改成功")
    public void changeMemberStatus(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
                                            @PathVariable Long memberId,
                                            @RequestBody @Valid ChangeStatusDTO changeStatusDTO) {
        organizationMemberService.changeMemberStatus(
                OrgMemberChangeStatusParamsBO.builder()
                        .orgId(sessionContext.orgId())
                        .operatorUserId(sessionContext.userId())
                        .memberId(memberId)
                        .status(changeStatusDTO.getStatus())
                        .build()
        );
    }

    @Operation(summary = "调整成员组织角色", description = "仅组织所有者可调整。不能修改所有者，也不能把成员设为所有者。")
    @RequireOrgOwner
    @PatchMapping("/{memberId}/role")
    @ResponseMessage("角色修改成功")
    public void changeMemberRole(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
                                 @PathVariable Long memberId,
                                 @RequestBody @Valid OrgMemberChangeRoleDTO changeRoleDTO) {
        organizationMemberService.changeMemberRole(
                OrgMemberChangeRoleParamsBO.builder()
                        .orgId(sessionContext.orgId())
                        .operatorUserId(sessionContext.userId())
                        .memberId(memberId)
                        .orgRole(changeRoleDTO.getOrgRole())
                        .build());
    }

    @Operation(summary = "分配成员自定义组织角色（多选覆盖）", description = "仅组织所有者可操作。空数组表示清空全部自定义管理角色。")
    @RequireOrgOwner
    @PutMapping("/{memberId}/roles")
    @ResponseMessage("角色分配成功")
    public List<OrgRoleBriefVO> assignMemberRoles(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
                                                  @PathVariable Long memberId,
                                                  @RequestBody @Valid OrgMemberAssignRolesDTO dto) {
        return organizationMemberService.assignMemberRoles(
                        sessionContext.orgId(), sessionContext.userId(), memberId, dto.getRoleIds())
                .stream()
                .map(r -> new OrgRoleBriefVO(r.id(), r.name()))
                .toList();
    }

    @Operation(
        summary = "分页查询加入组织邀请码",
        description = "只返回当前组织尚未过期且尚未手动失效的邀请码，按创建时间倒序"
    )
    @RequireOrgPermission(OrgPermission.INVITES)
    @PostMapping("/invite-codes")
    @ResponseMessage("查询成功")
    public PageResultVO<JoinInviteCodeVO> listJoinInviteCodes(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @RequestBody @Valid JoinInviteCodeListDTO dto) {
        PageResultBO<OrgAdminJoinInviteCodeResultBO> resultBO = organizationMemberService.listJoinInviteCodes(
                OrgAdminJoinInviteCodeListParamsBO.builder()
                        .orgId(sessionContext.orgId())
                        .status(dto.getStatus())
                        .page(new PageParamsBO(dto.getPageNum(), dto.getPageSize()))
                        .build()
        );
        List<JoinInviteCodeVO> list = resultBO.getList().stream()
                .map(bo -> {
                    JoinInviteCodeVO vo = new JoinInviteCodeVO();
                    BeanUtils.copyProperties(bo, vo);
                    return vo;
                })
                .toList();
        return new PageResultVO<>(list, resultBO.getTotal());
    }

    @Operation(
        summary = "生成加入组织邀请码（管理员）",
        description = "生成 6 位字母数字邀请码。必须指定到期时间；不传使用上限表示不限次数"
    )
    @RequireOrgPermission(OrgPermission.INVITES)
    @PostMapping("/invite-codes/join-org")
    @ResponseMessage("生成成功")
    public InviteCodeVO generateJoinOrgInviteCode(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @RequestBody @Valid GenerateJoinInviteCodeDTO dto) {
        OrgAdminGenerateJoinOrgInviteCodeResultBO resultBO = organizationMemberService.generateJoinOrgInviteCode(
                new OrgAdminGenerateJoinOrgInviteCodeParamsBO(
                        sessionContext.userId(), sessionContext.orgId(), dto.getExpiredAt(), dto.getMaxUses())
        );
        return InviteCodeVO.builder()
                .id(resultBO.getId())
                .inviteCode(resultBO.getInviteCode())
                .maxUses(resultBO.getMaxUses())
                .expireAt(resultBO.getExpiredAt().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")))
                .build();
    }

    @Operation(summary = "手动失效加入组织邀请码", description = "只能失效当前组织仍待使用的邀请码，失效后不再展示")
    @Parameter(name = "inviteId", description = "邀请记录 ID")
    @RequireOrgPermission(OrgPermission.INVITES)
    @PostMapping("/invite-codes/{inviteId}/revoke")
    @ResponseMessage("邀请码已失效")
    public void revokeJoinInviteCode(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long inviteId) {
        organizationMemberService.revokeJoinInviteCode(
                OrgAdminRevokeJoinInviteCodeParamsBO.builder()
                        .orgId(sessionContext.orgId())
                        .inviteId(inviteId)
                        .build());
    }
}
