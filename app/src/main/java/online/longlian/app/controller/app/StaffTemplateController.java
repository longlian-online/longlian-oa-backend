package online.longlian.app.controller.app;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.enumeration.OrganizationDeclaration;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.bo.organization.stafftemplate.OrganizationStaffTemplateResultBO;
import online.longlian.app.pojo.vo.app.StaffTemplateVO;
import online.longlian.app.service.organization.stafftemplate.OrganizationStaffTemplateService;
import org.springframework.beans.BeanUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "组织 Staff 名单模板", description = "当前组织可供导出 Staff 名单时使用的模板列表")
@RequestMapping("/app/staff-templates")
@RestController("appStaffTemplateController")
@RequiredArgsConstructor
public class StaffTemplateController {

    private final OrganizationStaffTemplateService organizationStaffTemplateService;

    @Operation(summary = "查询当前组织 Staff 名单模板列表", description = "返回当前组织全部未删除模板，按默认标记降序、优先级降序、ID 升序排列")
    @GetMapping("")
    @ResponseMessage("查询成功")
    public List<StaffTemplateVO> listTemplates(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext) {
        return organizationStaffTemplateService.listOrgTemplates(sessionContext.orgId()).stream()
                .map(StaffTemplateController::toVO)
                .toList();
    }

    private static StaffTemplateVO toVO(OrganizationStaffTemplateResultBO bo) {
        StaffTemplateVO vo = new StaffTemplateVO();
        BeanUtils.copyProperties(bo, vo);
        return vo;
    }
}
