package online.longlian.app.controller.app;

import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.workflow.item.ProjectItemListResultBO;
import online.longlian.app.pojo.bo.workflow.item.ProjectItemNodeResultBO;
import online.longlian.app.pojo.dto.app.ProjectItemListDTO;
import online.longlian.app.pojo.vo.app.ProjectItemListVO;
import online.longlian.app.pojo.vo.common.PageResultVO;
import online.longlian.app.usecase.deletion.DeletionRequestService;
import online.longlian.app.service.workflow.item.ItemService;
import online.longlian.common.enumeration.ItemNodeState;
import online.longlian.common.enumeration.TaskInstanceStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ItemControllerTest {

    @Mock
    private ItemService itemService;

    @Mock
    private DeletionRequestService deletionRequestService;

    @Test
    void listProjectItems_mapsBaseTaskIconOntoNodeVO() {
        ItemController controller = new ItemController(itemService, deletionRequestService);
        ProjectItemNodeResultBO nodeBO = ProjectItemNodeResultBO.builder()
                .name("嵌字")
                .baseTaskIcon("Type")
                .baseTaskColor("cyan")
                .sort(1)
                .parallelSort(0)
                .state(ItemNodeState.IN_PROGRESS)
                .taskStatus(TaskInstanceStatus.CLAIMED)
                .parallelCount(1)
                .build();
        ProjectItemListResultBO itemBO = ProjectItemListResultBO.builder()
                .id(10L)
                .title("第10话")
                .progressPercent(50)
                .currentNodeName("嵌字")
                .nodes(List.of(nodeBO))
                .build();
        when(itemService.listProjectItems(any()))
                .thenReturn(new PageResultBO<>(List.of(itemBO), 1L));

        ProjectItemListDTO dto = new ProjectItemListDTO();
        dto.setPageNum(1);
        dto.setPageSize(20);
        PageResultVO<ProjectItemListVO> result = controller.listProjectItems(
                new SessionContext(1L, 11L), 21L, dto);

        assertThat(result.getList()).singleElement().satisfies(item ->
                assertThat(item.getNodes()).singleElement().satisfies(node -> {
                    assertThat(node.getName()).isEqualTo("嵌字");
                    assertThat(node.getBaseTaskIcon()).isEqualTo("Type");
                    assertThat(node.getBaseTaskColor()).isEqualTo("cyan");
                    assertThat(node.getTaskStatus()).isEqualTo(TaskInstanceStatus.CLAIMED);
                }));
    }

    @Test
    void updateProjectItem_delegatesToItemService() {
        ItemController controller = new ItemController(itemService, deletionRequestService);
        online.longlian.app.pojo.dto.app.ProjectItemUpdateDTO dto =
                new online.longlian.app.pojo.dto.app.ProjectItemUpdateDTO();
        dto.setTitle("第10话（修）");

        controller.updateProjectItem(new SessionContext(1L, 11L), 21L, 10L, dto);

        org.mockito.Mockito.verify(itemService).updateProjectItem(
                online.longlian.app.pojo.bo.workflow.item.ItemUpdateParamsBO.builder()
                        .projectId(21L)
                        .itemId(10L)
                        .orgId(11L)
                        .userId(1L)
                        .title("第10话（修）")
                        .build());
    }
}
