package online.longlian.app.controller.open;

import online.longlian.app.common.constants.OpenApiConstants;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.infra.idempotency.OpenWriteCommandService;
import online.longlian.app.pojo.bo.common.TaskFormFieldBO;
import online.longlian.app.pojo.bo.project.ProjectCreateParamsBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetUpdateParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemCreateParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemCreateResultBO;
import online.longlian.app.pojo.bo.workflow.item.ItemCreatedNodeResultBO;
import online.longlian.app.pojo.bo.workflow.template.option.TaskTemplateOptionNodeResultBO;
import online.longlian.app.pojo.bo.workflow.template.option.TaskTemplateOptionResultBO;
import online.longlian.app.pojo.dto.open.OpenProjectCreateDTO;
import online.longlian.app.pojo.dto.open.OpenProjectItemCreateDTO;
import online.longlian.app.pojo.dto.open.OpenProjectItemNodeCreateDTO;
import online.longlian.app.pojo.dto.open.OpenProjectWorkflowPresetUpdateDTO;
import online.longlian.app.pojo.vo.open.OpenProjectItemCreatedVO;
import online.longlian.app.pojo.vo.open.OpenResourceCreatedVO;
import online.longlian.app.pojo.vo.open.OpenTaskTemplateNodeVO;
import online.longlian.app.pojo.vo.open.OpenTaskTemplateOptionVO;
import online.longlian.app.service.project.ProjectService;
import online.longlian.app.service.project.ProjectWorkflowPresetService;
import online.longlian.app.service.workflow.item.ItemService;
import online.longlian.app.service.workflow.template.option.TaskTemplateOptionService;
import online.longlian.common.enumeration.Status;
import online.longlian.common.enumeration.TaskInstanceStatus;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OpenProjectCommandControllerTest {

    @Test
    void shouldCreateProjectAndItemWithDefaults() {
        OpenWriteCommandService writeService = mock(OpenWriteCommandService.class);
        when(writeService.execute(any(), any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(1)).get());
        ProjectService projectService = mock(ProjectService.class);
        ProjectWorkflowPresetService presetService = mock(ProjectWorkflowPresetService.class);
        ItemService itemService = mock(ItemService.class);
        when(projectService.createProject(any())).thenReturn(888L);
        when(itemService.createProjectItem(any())).thenReturn(new ItemCreateResultBO(
                999L,
                List.of(
                        new ItemCreatedNodeResultBO(5001L, 5L, "翻译",
                                List.of(new TaskFormFieldBO("doc", "译文", "file", true, List.of())),
                                1, 1, TaskInstanceStatus.PENDING, 0L),
                        new ItemCreatedNodeResultBO(5002L, 6L, "校对", null,
                                2, 1, TaskInstanceStatus.PENDING, 0L))));

        OpenProjectCommandController controller =
                new OpenProjectCommandController(writeService, projectService, presetService, itemService);
        OpenApiPrincipal principal = new OpenApiPrincipal(1L, 10L, 20L);

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/open/v1/projects");
        req.addHeader("X-Idempotency-Key", "idem-1");
        req.setAttribute(OpenApiConstants.BODY_HASH_ATTRIBUTE, "hash");

        OpenProjectCreateDTO projectDto = new OpenProjectCreateDTO();
        projectDto.setTitle("新企划");
        projectDto.setAlias("别名");
        projectDto.setTypeId(3L);
        projectDto.setCoverFileId(4L);

        OpenResourceCreatedVO createdProject =
                (OpenResourceCreatedVO) controller.createProject(req, principal, projectDto);
        assertThat(createdProject.getId()).isEqualTo(888L);

        ArgumentCaptor<ProjectCreateParamsBO> projCaptor = ArgumentCaptor.forClass(ProjectCreateParamsBO.class);
        verify(projectService).createProject(projCaptor.capture());
        assertThat(projCaptor.getValue().getMetadata()).isEqualTo("{\"tags\":[]}");
        assertThat(projCaptor.getValue().getDescription()).isEqualTo("");

        OpenProjectItemNodeCreateDTO nodeDto = new OpenProjectItemNodeCreateDTO();
        nodeDto.setBaseTaskId(5L);
        nodeDto.setSort(1);
        nodeDto.setParallelSort(1);
        nodeDto.setName("翻译");
        OpenProjectItemCreateDTO itemDto = new OpenProjectItemCreateDTO();
        itemDto.setTitle("第1话");
        itemDto.setTaskTemplateId(6L);
        itemDto.setNodes(List.of(nodeDto));

        OpenProjectItemCreatedVO createdItem =
                (OpenProjectItemCreatedVO) controller.createProjectItem(req, principal, 888L, itemDto);
        assertThat(createdItem.getId()).isEqualTo(999L);
        assertThat(createdItem.getNodes()).satisfiesExactly(
                node -> {
                    assertThat(node.getTaskInstanceId()).isEqualTo(5001L);
                    assertThat(node.getBaseTaskId()).isEqualTo(5L);
                    assertThat(node.getName()).isEqualTo("翻译");
                    assertThat(node.getSubmitFields()).singleElement().satisfies(field -> {
                        assertThat(field.getKey()).isEqualTo("doc");
                        assertThat(field.getLabel()).isEqualTo("译文");
                        assertThat(field.getType()).isEqualTo("file");
                        assertThat(field.getRequired()).isTrue();
                        assertThat(field.getOptions()).isEmpty();
                    });
                    assertThat(node.getSort()).isEqualTo(1);
                    assertThat(node.getParallelSort()).isEqualTo(1);
                    assertThat(node.getTaskStatus()).isEqualTo(TaskInstanceStatus.PENDING);
                    assertThat(node.getRevision()).isEqualTo(0L);
                },
                node -> {
                    assertThat(node.getTaskInstanceId()).isEqualTo(5002L);
                    assertThat(node.getSubmitFields()).isEmpty();
                });

        when(itemService.createProjectItem(any())).thenReturn(new ItemCreateResultBO(1000L, null));
        OpenProjectItemCreatedVO createdWithoutNodes =
                (OpenProjectItemCreatedVO) controller.createProjectItem(req, principal, 888L, itemDto);
        assertThat(createdWithoutNodes.getId()).isEqualTo(1000L);
        assertThat(createdWithoutNodes.getNodes()).isEmpty();

        ArgumentCaptor<ItemCreateParamsBO> itemCaptor = ArgumentCaptor.forClass(ItemCreateParamsBO.class);
        verify(itemService, org.mockito.Mockito.times(2)).createProjectItem(itemCaptor.capture());
        assertThat(itemCaptor.getValue().getProjectId()).isEqualTo(888L);
        assertThat(itemCaptor.getValue().isAllowAdminOverride()).isTrue();
        assertThat(itemCaptor.getValue().getNodes()).hasSize(1);

        OpenProjectItemCreatedVO emptyCreatedVo = new OpenProjectItemCreatedVO();
        emptyCreatedVo.setId(2L);
        emptyCreatedVo.setNodes(List.of());
        assertThat(emptyCreatedVo.getId()).isEqualTo(2L);
        assertThat(emptyCreatedVo.getNodes()).isEmpty();

        OpenResourceCreatedVO emptyVo = new OpenResourceCreatedVO();
        emptyVo.setId(1L);
        assertThat(emptyVo.getId()).isEqualTo(1L);

        OpenProjectWorkflowPresetUpdateDTO.OpenProjectTaskAssigneeDTO assigneeDto =
                new OpenProjectWorkflowPresetUpdateDTO.OpenProjectTaskAssigneeDTO();
        assigneeDto.setBaseTaskId(5L);
        assigneeDto.setUserId(10L);
        OpenProjectWorkflowPresetUpdateDTO presetDto = new OpenProjectWorkflowPresetUpdateDTO();
        presetDto.setDefaultTaskTemplateId(6L);
        presetDto.setAssignees(List.of(assigneeDto));

        Object presetRes = controller.updateProjectWorkflowPreset(req, principal, 888L, presetDto);
        assertThat(presetRes).isNull();

        ArgumentCaptor<ProjectWorkflowPresetUpdateParamsBO> presetCaptor =
                ArgumentCaptor.forClass(ProjectWorkflowPresetUpdateParamsBO.class);
        verify(presetService).updatePreset(presetCaptor.capture());
        assertThat(presetCaptor.getValue().isAllowAdminOverride()).isTrue();
        assertThat(presetCaptor.getValue().getDefaultTaskTemplateId()).isEqualTo(6L);
        assertThat(presetCaptor.getValue().getAssignees()).hasSize(1);
    }

    @Test
    void shouldListTaskTemplatesIncludingEmptyNodes() {
        TaskTemplateOptionService optionService = mock(TaskTemplateOptionService.class);
        TaskTemplateOptionNodeResultBO node = TaskTemplateOptionNodeResultBO.builder()
                .baseTaskId(11L).baseTaskName("翻译").baseTaskStatus(Status.ENABLED)
                .sort(1).parallelSort(1).build();
        when(optionService.listOptions(any())).thenReturn(List.of(
                TaskTemplateOptionResultBO.builder().id(100L).name("标准流程").nodes(List.of(node)).build(),
                TaskTemplateOptionResultBO.builder().id(101L).name("空模板").nodes(null).build()));

        OpenTaskTemplateController controller = new OpenTaskTemplateController(optionService);
        List<OpenTaskTemplateOptionVO> list = controller.listTaskTemplates(new OpenApiPrincipal(1L, 10L, 20L));

        assertThat(list).hasSize(2);
        assertThat(list.get(0).getId()).isEqualTo(100L);
        assertThat(list.get(0).getNodes()).hasSize(1);
        assertThat(list.get(0).getNodes().getFirst().getBaseTaskId()).isEqualTo(11L);
        assertThat(list.get(1).getNodes()).isEmpty();

        OpenTaskTemplateOptionVO emptyOpt = new OpenTaskTemplateOptionVO();
        emptyOpt.setId(1L);
        OpenTaskTemplateNodeVO emptyNode = new OpenTaskTemplateNodeVO();
        emptyNode.setBaseTaskId(2L);
        assertThat(emptyOpt.getId()).isEqualTo(1L);
        assertThat(emptyNode.getBaseTaskId()).isEqualTo(2L);
    }

    @Test
    void shouldEncodeStructuredTagsAndFieldsRejectConflictAndResolveNodeAssignees() {
        OpenWriteCommandService writeService = mock(OpenWriteCommandService.class);
        when(writeService.execute(any(), any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(1)).get());
        ProjectService projectService = mock(ProjectService.class);
        ProjectWorkflowPresetService presetService = mock(ProjectWorkflowPresetService.class);
        ItemService itemService = mock(ItemService.class);
        online.longlian.app.service.user.UserSummaryResolver userResolver =
                mock(online.longlian.app.service.user.UserSummaryResolver.class);
        OpenProjectCommandController controller = new OpenProjectCommandController(
                writeService, projectService, presetService, itemService, userResolver);
        OpenApiPrincipal principal = new OpenApiPrincipal(1L, 10L, 20L);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/open/v1/projects");
        req.addHeader("X-Idempotency-Key", "idem-2");
        req.setAttribute(OpenApiConstants.BODY_HASH_ATTRIBUTE, "hash");

        OpenProjectCreateDTO conflictDto = new OpenProjectCreateDTO();
        conflictDto.setTitle("冲突企划");
        conflictDto.setAlias("C");
        conflictDto.setTypeId(3L);
        conflictDto.setCoverFileId(4L);
        conflictDto.setMetadata("{\"tags\":[]}");
        conflictDto.setTags(List.of(new online.longlian.app.pojo.dto.open.OpenProjectTagDTO("连载", null, "blue")));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> controller.createProject(req, principal, conflictDto))
                .isInstanceOf(online.longlian.app.common.exception.AppException.class);

        when(projectService.createProject(any())).thenReturn(889L);
        OpenProjectCreateDTO structuredDto = new OpenProjectCreateDTO();
        structuredDto.setTitle("结构化企划");
        structuredDto.setAlias("S");
        structuredDto.setTypeId(3L);
        structuredDto.setCoverFileId(4L);
        structuredDto.setTags(List.of(new online.longlian.app.pojo.dto.open.OpenProjectTagDTO("连载", "周刊", "blue")));
        structuredDto.setCustomFields(List.of(new online.longlian.app.pojo.dto.open.OpenProjectCustomFieldDTO("原作", "甲")));
        controller.createProject(req, principal, structuredDto);

        ArgumentCaptor<ProjectCreateParamsBO> projCaptor = ArgumentCaptor.forClass(ProjectCreateParamsBO.class);
        verify(projectService).createProject(projCaptor.capture());
        assertThat(projCaptor.getValue().getMetadata()).contains("\"tags\"").contains("\"fields\"");

        when(itemService.createProjectItem(any())).thenReturn(new ItemCreateResultBO(
                1001L,
                List.of(new ItemCreatedNodeResultBO(
                        7001L, 5001L, 5L, "翻译", List.of(), 1, 1, TaskInstanceStatus.CLAIMED, 0L, 88L))));
        when(userResolver.resolveByIds(List.of(88L))).thenReturn(java.util.Map.of(
                88L, new online.longlian.app.pojo.bo.common.UserSummaryBO(88L, "u88", "译者88", null, null, null)));

        OpenProjectItemNodeCreateDTO nodeDto = new OpenProjectItemNodeCreateDTO();
        nodeDto.setBaseTaskId(5L);
        nodeDto.setSort(1);
        nodeDto.setParallelSort(1);
        nodeDto.setAssigneeId(88L);
        OpenProjectItemCreateDTO itemDto = new OpenProjectItemCreateDTO();
        itemDto.setTitle("第2话");
        itemDto.setNodes(List.of(nodeDto));

        OpenProjectItemCreatedVO created = (OpenProjectItemCreatedVO) controller.createProjectItem(req, principal, 889L, itemDto);
        assertThat(created.getNodes()).singleElement().satisfies(node -> {
            assertThat(node.getNodeId()).isEqualTo(7001L);
            assertThat(node.getAssignee()).isEqualTo(new online.longlian.app.pojo.vo.open.OpenUserRefVO(88L, "译者88"));
        });
    }
}
