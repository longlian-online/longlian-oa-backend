package online.longlian.app.controller.orgadmin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.enumeration.OrganizationDeclaration;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.organization.stafftemplate.OrganizationStaffTemplateCreateParamsBO;
import online.longlian.app.pojo.bo.organization.stafftemplate.OrganizationStaffTemplateListParamsBO;
import online.longlian.app.pojo.bo.organization.stafftemplate.OrganizationStaffTemplateResultBO;
import online.longlian.app.pojo.bo.organization.stafftemplate.OrganizationStaffTemplateUpdateParamsBO;
import online.longlian.app.pojo.dto.orgadmin.OrganizationStaffTemplateCreateDTO;
import online.longlian.app.pojo.dto.orgadmin.OrganizationStaffTemplateListDTO;
import online.longlian.app.pojo.dto.orgadmin.OrganizationStaffTemplateUpdateDTO;
import online.longlian.app.pojo.vo.common.PageResultVO;
import online.longlian.app.pojo.vo.orgadmin.OrganizationStaffTemplateVO;
import online.longlian.app.service.organization.stafftemplate.OrganizationStaffTemplateService;
import org.springframework.beans.BeanUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "组织 Staff 名单模板", description = "组织自定义 Staff 名单模板的增删改查与默认模板配置，仅管理员可操作")
@RequestMapping("/orgadmin/staff-templates")
@RestController("orgAdminOrganizationStaffTemplateController")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ORG_ADMIN')")
public class OrganizationStaffTemplateController {

    private final OrganizationStaffTemplateService organizationStaffTemplateService;

    @Operation(summary = "分页查询组织 Staff 名单模板", description = "支持模板名称模糊搜索，默认按创建时间倒序")
    @GetMapping("")
    @ResponseMessage("查询成功")
    public PageResultVO<OrganizationStaffTemplateVO> listTemplates(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @ModelAttribute @Valid OrganizationStaffTemplateListDTO listDTO) {
        PageResultBO<OrganizationStaffTemplateResultBO> resultBO = organizationStaffTemplateService.listTemplates(
                OrganizationStaffTemplateListParamsBO.builder()
                        .orgId(sessionContext.orgId())
                        .keyword(listDTO.getKeyword())
                        .orderDir(listDTO.getOrderDir())
                        .page(new PageParamsBO(listDTO.getPageNum(), listDTO.getPageSize()))
                        .build());
        List<OrganizationStaffTemplateVO> list = resultBO.getList().stream()
                .map(OrganizationStaffTemplateController::toVO)
                .toList();
        return new PageResultVO<>(list, resultBO.getTotal());
    }

    @Operation(summary = "查询组织 Staff 名单模板详情")
    @GetMapping("/{templateId}")
    @ResponseMessage("查询成功")
    public OrganizationStaffTemplateVO getTemplate(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long templateId) {
        OrganizationStaffTemplateResultBO result = organizationStaffTemplateService.getTemplate(
                sessionContext.orgId(), templateId);
        return toVO(result);
    }

    @Operation(summary = "创建组织 Staff 名单模板")
    @PostMapping("")
    @ResponseMessage("创建成功")
    public OrganizationStaffTemplateVO createTemplate(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @RequestBody @Valid OrganizationStaffTemplateCreateDTO dto) {
        OrganizationStaffTemplateResultBO result = organizationStaffTemplateService.createTemplate(
                OrganizationStaffTemplateCreateParamsBO.builder()
                        .orgId(sessionContext.orgId())
                        .creatorId(sessionContext.userId())
                        .name(dto.getName())
                        .description(dto.getDescription())
                        .groupMode(dto.getGroupMode())
                        .nameSource(dto.getNameSource())
                        .includeScope(dto.getIncludeScope())
                        .headerTemplate(dto.getHeaderTemplate())
                        .itemTemplate(dto.getItemTemplate())
                        .footerTemplate(dto.getFooterTemplate())
                        .memberSeparator(dto.getMemberSeparator())
                        .itemSeparator(dto.getItemSeparator())
                        .isDefault(dto.getIsDefault())
                        .priority(dto.getPriority())
                        .build());
        return toVO(result);
    }

    @Operation(summary = "修改组织 Staff 名单模板")
    @PutMapping("/{templateId}")
    @ResponseMessage("修改成功")
    public void updateTemplate(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long templateId,
            @RequestBody @Valid OrganizationStaffTemplateUpdateDTO dto) {
        organizationStaffTemplateService.updateTemplate(
                OrganizationStaffTemplateUpdateParamsBO.builder()
                        .templateId(templateId)
                        .orgId(sessionContext.orgId())
                        .name(dto.getName())
                        .description(dto.getDescription())
                        .groupMode(dto.getGroupMode())
                        .nameSource(dto.getNameSource())
                        .includeScope(dto.getIncludeScope())
                        .headerTemplate(dto.getHeaderTemplate())
                        .itemTemplate(dto.getItemTemplate())
                        .footerTemplate(dto.getFooterTemplate())
                        .memberSeparator(dto.getMemberSeparator())
                        .itemSeparator(dto.getItemSeparator())
                        .isDefault(dto.getIsDefault())
                        .priority(dto.getPriority())
                        .build());
    }

    @Operation(summary = "设为默认 Staff 名单模板")
    @PatchMapping("/{templateId}/default")
    @ResponseMessage("设置成功")
    public void setDefaultTemplate(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long templateId) {
        organizationStaffTemplateService.setDefaultTemplate(sessionContext.orgId(), templateId);
    }

    @Operation(summary = "删除组织 Staff 名单模板")
    @DeleteMapping("/{templateId}")
    @ResponseMessage("删除成功")
    public void deleteTemplate(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long templateId) {
        organizationStaffTemplateService.deleteTemplate(sessionContext.orgId(), templateId);
    }

    private static OrganizationStaffTemplateVO toVO(OrganizationStaffTemplateResultBO bo) {
        OrganizationStaffTemplateVO vo = new OrganizationStaffTemplateVO();
        BeanUtils.copyProperties(bo, vo);
        return vo;
    }
}
