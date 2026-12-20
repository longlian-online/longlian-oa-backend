package online.longlian.app.controller.open;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.pojo.bo.common.TaskFormFieldBO;
import online.longlian.app.pojo.vo.open.OpenBaseTaskOptionVO;
import online.longlian.app.pojo.vo.open.OpenMemberOptionVO;
import online.longlian.app.pojo.vo.open.OpenPresetFieldVO;
import online.longlian.app.pojo.vo.open.OpenPresetTagVO;
import online.longlian.app.pojo.vo.open.OpenSubmitFieldVO;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.service.organization.presetfield.OrganizationPresetFieldService;
import online.longlian.app.service.organization.presettag.OrganizationPresetTagService;
import online.longlian.app.service.workflow.basetask.BaseTaskService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;

/**
 * 开放面组织协作目录查询：组员目录、预置表单字段、预制标签与启用原子任务。
 */
@RequiredArgsConstructor
@Tag(name = "开放接口-组织目录", description = "密钥认证的组员选项、预置字段、预制标签与原子任务查询")
@SecurityRequirement(name = "XApiKey")
@RequestMapping("/open/v1")
@RestController
public class OpenDirectoryController {

    private final OrganizationMembershipService organizationMembershipService;
    private final OrganizationPresetFieldService organizationPresetFieldService;
    private final OrganizationPresetTagService organizationPresetTagService;
    private final BaseTaskService baseTaskService;

    @Operation(summary = "查询当前组织启用组员列表",
            description = "传入 projectId 时将已加入该企划的成员置顶并标记 projectMember=true；支持 keyword 按昵称不区分大小写模糊过滤")
    @GetMapping("/members")
    public List<OpenMemberOptionVO> listMembers(
            @AuthenticationPrincipal OpenApiPrincipal principal,
            @Parameter(description = "企划ID，传入时优先返回已加入该企划的成员")
            @RequestParam(required = false) Long projectId,
            @Parameter(description = "昵称模糊搜索关键词")
            @RequestParam(required = false) String keyword) {
        String needle = StringUtils.hasText(keyword) ? keyword.trim().toLowerCase(Locale.ROOT) : null;
        return organizationMembershipService.listEnabledMembers(principal.orgId(), projectId).stream()
                .filter(member -> needle == null
                        || (member.nickname() != null && member.nickname().toLowerCase(Locale.ROOT).contains(needle)))
                .map(member -> new OpenMemberOptionVO(
                        member.userId(),
                        member.nickname(),
                        Boolean.TRUE.equals(member.projectMember())))
                .toList();
    }

    @Operation(summary = "查询当前组织预置表单字段列表",
            description = "按创建时间倒序、ID 升序返回，供企划创建与编辑填写自定义字段时发现可用字段")
    @GetMapping("/preset-fields")
    public List<OpenPresetFieldVO> listPresetFields(
            @AuthenticationPrincipal OpenApiPrincipal principal) {
        return organizationPresetFieldService.listPresetFieldOptions(principal.orgId()).stream()
                .map(field -> new OpenPresetFieldVO(field.getId(), field.getName()))
                .toList();
    }

    @Operation(summary = "查询当前组织预制标签列表",
            description = "按优先级降序、ID 升序返回，供企划创建与编辑填写标签时发现推荐标签")
    @GetMapping("/preset-tags")
    public List<OpenPresetTagVO> listPresetTags(
            @AuthenticationPrincipal OpenApiPrincipal principal) {
        return organizationPresetTagService.listPresetTagOptions(principal.orgId()).stream()
                .map(tag -> new OpenPresetTagVO(tag.getId(), tag.getName(), tag.getColor()))
                .toList();
    }

    @Operation(summary = "查询当前组织启用中的原子任务目录",
            description = "仅返回当前组织启用（ENABLED）的原子任务及提交表单定义，供新建项目和编辑任务流时组装节点")
    @GetMapping("/base-tasks")
    public List<OpenBaseTaskOptionVO> listBaseTasks(
            @AuthenticationPrincipal OpenApiPrincipal principal) {
        return baseTaskService.listEnabledOptionsWithFields(principal.orgId()).stream()
                .map(bo -> new OpenBaseTaskOptionVO(
                        bo.id(),
                        bo.name(),
                        bo.description(),
                        bo.submitFields() == null ? List.of() : bo.submitFields().stream().map(this::toFieldVO).toList()))
                .toList();
    }

    private OpenSubmitFieldVO toFieldVO(TaskFormFieldBO field) {
        return new OpenSubmitFieldVO(field.key(), field.label(), field.type(), field.required(), field.options());
    }
}
