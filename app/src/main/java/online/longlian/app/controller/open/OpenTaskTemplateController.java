package online.longlian.app.controller.open;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.pojo.bo.workflow.template.option.TaskTemplateOptionNodeResultBO;
import online.longlian.app.pojo.bo.workflow.template.option.TaskTemplateOptionResultBO;
import online.longlian.app.pojo.bo.workflow.template.option.TaskTemplateOptionsParamsBO;
import online.longlian.app.pojo.vo.open.OpenTaskTemplateNodeVO;
import online.longlian.app.pojo.vo.open.OpenTaskTemplateOptionVO;
import online.longlian.app.service.workflow.template.option.TaskTemplateOptionService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 开放面流程模板查询。仅返回当前密钥组织内启用中的组织通用模板（不暴露个人模板）。
 */
@RequiredArgsConstructor
@Tag(name = "开放接口-流程模板", description = "密钥认证的组织通用流程模板查询")
@SecurityRequirement(name = "XApiKey")
@RequestMapping("/open/v1/task-templates")
@RestController
public class OpenTaskTemplateController {

    private final TaskTemplateOptionService taskTemplateOptionService;

    @Operation(summary = "查询可用组织通用流程模板列表",
            description = "仅返回当前组织启用中的组织通用模板及节点定义（不暴露个人模板），供创建项目与设置默认流程使用")
    @GetMapping
    public List<OpenTaskTemplateOptionVO> listTaskTemplates(
            @AuthenticationPrincipal OpenApiPrincipal principal) {
        List<TaskTemplateOptionResultBO> options = taskTemplateOptionService.listOptions(
                TaskTemplateOptionsParamsBO.builder()
                        .orgId(principal.orgId())
                        .userId(principal.userId())
                        .includePersonal(false)
                        .build());
        return options.stream()
                .map(bo -> new OpenTaskTemplateOptionVO(
                        bo.getId(),
                        bo.getName(),
                        bo.getDescription(),
                        bo.getNodes() == null ? List.of() : bo.getNodes().stream().map(this::toNodeVO).toList()))
                .toList();
    }

    private OpenTaskTemplateNodeVO toNodeVO(TaskTemplateOptionNodeResultBO node) {
        return new OpenTaskTemplateNodeVO(
                node.getBaseTaskId(),
                node.getBaseTaskName(),
                node.getBaseTaskStatus(),
                node.getSort(),
                node.getParallelSort());
    }
}
