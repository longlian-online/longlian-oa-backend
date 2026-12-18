package online.longlian.app.controller.app;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.enumeration.OrganizationDeclaration;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.bo.workflow.template.option.TaskTemplateOptionNodeResultBO;
import online.longlian.app.pojo.bo.workflow.template.option.TaskTemplateOptionResultBO;
import online.longlian.app.pojo.bo.workflow.template.option.TaskTemplateOptionsParamsBO;
import online.longlian.app.pojo.vo.app.TaskTemplateOptionNodeVO;
import online.longlian.app.pojo.vo.app.TaskTemplateOptionVO;
import online.longlian.app.service.workflow.template.option.TaskTemplateOptionService;
import org.springframework.beans.BeanUtils;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@Tag(name = "流程模板接口", description = "用户端流程模板查询，提供创建项目时的模板下拉选项")
@RequestMapping("/app/task-template")
@RestController
@RequiredArgsConstructor
public class TaskTemplateController {

    private final TaskTemplateOptionService taskTemplateService;

    @Operation(
            summary = "获取用户可选流程模板",
            description = "创建项目弹窗使用的流程模板下拉选项，仅返回当前组织启用中的组织通用模板"
    )
    @GetMapping("/options")
    @ResponseMessage("查询成功")
    public List<TaskTemplateOptionVO> listTaskTemplateOptions(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext) {
        List<TaskTemplateOptionResultBO> resultBOList = taskTemplateService.listOptions(
                TaskTemplateOptionsParamsBO.builder()
                        .orgId(sessionContext.orgId())
                        .userId(sessionContext.userId())
                        .build());
        return resultBOList.stream().map(bo -> {
            TaskTemplateOptionVO optionVO = new TaskTemplateOptionVO();
            BeanUtils.copyProperties(bo, optionVO, "nodes");
            optionVO.setNodes(bo.getNodes().stream().map(nodeBO -> {
                TaskTemplateOptionNodeVO nodeVO = new TaskTemplateOptionNodeVO();
                BeanUtils.copyProperties(nodeBO, nodeVO);
                return nodeVO;
            }).toList());
            return optionVO;
        }).toList();
    }
}
