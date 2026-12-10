package online.longlian.app.controller.app;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.enumeration.OrganizationDeclaration;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.bo.organization.MyOrgProfileResultBO;
import online.longlian.app.pojo.bo.organization.UpdateMyOrgProfileParamsBO;
import online.longlian.app.pojo.dto.app.UpdateMyOrgProfileDTO;
import online.longlian.app.pojo.vo.app.MemberOptionVO;
import online.longlian.app.pojo.vo.app.MyOrgProfileVO;
import online.longlian.app.service.organization.OrganizationMembershipService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "组织组员", description = "当前组织组员选项与个人组织档案")
@RequestMapping("/app/members")
@RestController("appMemberController")
@RequiredArgsConstructor
public class MemberController {
    private final OrganizationMembershipService organizationMembershipService;

    @Operation(
            summary = "查询当前组织组员",
            description = "返回当前组织全部启用组员；传入 projectId 时将已加入该企划的成员排在前列并标注 projectMember"
    )
    @GetMapping("")
    @ResponseMessage("查询成功")
    public List<MemberOptionVO> listMembers(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @Parameter(description = "企划ID，传入时优先展示已加入该企划的成员")
            @RequestParam(required = false) Long projectId) {
        return organizationMembershipService.listEnabledMembers(sessionContext.orgId(), projectId).stream()
                .map(member -> MemberOptionVO.builder()
                        .userId(member.userId())
                        .nickname(member.nickname())
                        .projectMember(member.projectMember())
                        .build())
                .toList();
    }

    @Operation(summary = "获取当前用户在当前组织的成员档案", description = "返回成员 ID、组织角色、Staff 署名与入组时间")
    @GetMapping("/me")
    @ResponseMessage("查询成功")
    public MyOrgProfileVO getMyOrgProfile(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext) {
        MyOrgProfileResultBO result = organizationMembershipService.getMyOrgProfile(
                sessionContext.userId(), sessionContext.orgId());
        return MyOrgProfileVO.builder()
                .memberId(result.getMemberId())
                .orgId(result.getOrgId())
                .orgRole(result.getOrgRole())
                .staffName(result.getStaffName())
                .joinedAt(result.getJoinedAt())
                .build();
    }

    @Operation(summary = "更新当前用户在当前组织的成员档案", description = "仅成员本人可维护自己在当前组织的 Staff 署名，null 或空白表示清空")
    @PatchMapping("/me/profile")
    @ResponseMessage("更新成功")
    public void updateMyOrgProfile(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @RequestBody @Valid UpdateMyOrgProfileDTO dto) {
        organizationMembershipService.updateMyOrgProfile(UpdateMyOrgProfileParamsBO.builder()
                .userId(sessionContext.userId())
                .orgId(sessionContext.orgId())
                .staffName(dto.getStaffName())
                .build());
    }
}
