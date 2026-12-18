package online.longlian.app.controller.open;

import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.pojo.bo.workflow.flow.ItemTaskFlowResultBO;
import online.longlian.app.pojo.bo.workflow.flow.ItemTaskNodeResultBO;
import online.longlian.app.pojo.vo.open.OpenItemFlowVO;
import online.longlian.app.service.workflow.flow.ItemTaskFlowService;
import online.longlian.common.enumeration.ItemStatus;
import online.longlian.common.enumeration.TaskInstanceStatus;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OpenItemFlowControllerTest {

    @Test
    void shouldMapItemStatusEnumAndParseRevisionAsLong() {
        ItemTaskFlowService flowService = mock(ItemTaskFlowService.class);
        ItemTaskNodeResultBO n1 = ItemTaskNodeResultBO.builder()
                .id(901L).baseTaskId(1L).name("翻译").sort(1).parallelSort(1)
                .slotIndex(1).slotTotal(1).removable(false)
                .assigneeId(11L).assigneeNickname("译者A")
                .taskInstanceId(100L).taskStatus(TaskInstanceStatus.CLAIMED).revision("5").build();
        ItemTaskNodeResultBO n2 = ItemTaskNodeResultBO.builder()
                .baseTaskId(2L).name("校对").sort(2).parallelSort(1)
                .taskInstanceId(null).taskStatus(null).revision("").build();
        ItemTaskNodeResultBO n3 = ItemTaskNodeResultBO.builder()
                .baseTaskId(3L).name("嵌字").sort(3).parallelSort(1)
                .taskInstanceId(102L).taskStatus(TaskInstanceStatus.PENDING).revision("bad").build();
        ItemTaskFlowResultBO bo = ItemTaskFlowResultBO.builder()
                .itemTitle("第1话")
                .status(ItemStatus.IN_PROGRESS)
                .hasSubmissionRecord(false)
                .nodes(List.of(n1, n2, n3))
                .build();
        when(flowService.getItemTaskFlow(10L, 20L)).thenReturn(bo);

        OpenItemFlowController controller = new OpenItemFlowController(flowService);
        OpenItemFlowVO vo = controller.getItemTaskFlow(new OpenApiPrincipal(1L, 2L, 20L), 10L);

        assertThat(vo.getStatus()).isEqualTo(ItemStatus.IN_PROGRESS);
        assertThat(vo.getNodes()).hasSize(3);
        assertThat(vo.getNodes().get(0).getRevision()).isEqualTo(5L);
        assertThat(vo.getNodes().get(1).getRevision()).isNull();
        assertThat(vo.getNodes().get(2).getRevision()).isNull();

        online.longlian.app.pojo.vo.open.OpenTaskDetailVO.TaskAssigneeVO assignee =
                new online.longlian.app.pojo.vo.open.OpenTaskDetailVO.TaskAssigneeVO();
        assignee.setUserId(99L);
        assignee.setNickname("测试");
        assertThat(assignee.getUserId()).isEqualTo(99L);
        assertThat(assignee.getNickname()).isEqualTo("测试");
    }
}
