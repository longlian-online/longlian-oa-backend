package online.longlian.app.controller.open;

import online.longlian.app.common.constants.OpenApiConstants;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.infra.idempotency.OpenWriteCommandService;
import online.longlian.app.pojo.bo.workflow.flow.ItemTaskFlowUpdateParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemCompleteParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemDeleteParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemOrderEntryResultBO;
import online.longlian.app.pojo.bo.workflow.item.ItemOrderQueryParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemReorderParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemUpdateParamsBO;
import online.longlian.app.pojo.dto.open.OpenDeletionReasonDTO;
import online.longlian.app.pojo.dto.open.OpenItemFlowUpdateDTO;
import online.longlian.app.pojo.dto.open.OpenProjectItemReorderDTO;
import online.longlian.app.pojo.dto.open.OpenProjectItemUpdateDTO;
import online.longlian.app.pojo.vo.open.OpenProjectItemOrderEntryVO;
import online.longlian.app.service.workflow.flow.ItemTaskFlowService;
import online.longlian.app.service.workflow.item.ItemService;
import online.longlian.app.usecase.deletion.DeletionRequestService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OpenProjectItemLifecycleControllerTest {

    @Mock
    private OpenWriteCommandService writeService;
    @Mock
    private ItemService itemService;
    @Mock
    private DeletionRequestService deletionRequestService;
    @Mock
    private ItemTaskFlowService itemTaskFlowService;

    private OpenProjectItemLifecycleController itemController;
    private OpenItemFlowCommandController flowController;
    private final OpenApiPrincipal principal = new OpenApiPrincipal(1L, 10L, 20L);

    @BeforeEach
    void setUp() {
        lenient().when(writeService.execute(any(), any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(1)).get());
        itemController = new OpenProjectItemLifecycleController(writeService, itemService, deletionRequestService);
        flowController = new OpenItemFlowCommandController(writeService, itemTaskFlowService);
    }

    private MockHttpServletRequest req() {
        MockHttpServletRequest r = new MockHttpServletRequest("POST", "/open/v1/projects/100/items/200");
        r.addHeader("X-Idempotency-Key", "idem-item");
        r.setAttribute(OpenApiConstants.BODY_HASH_ATTRIBUTE, "hash");
        return r;
    }

    @Test
    void itemLifecycleAndOrder_enforcesStrictLeader() {
        OpenProjectItemUpdateDTO updateDto = new OpenProjectItemUpdateDTO();
        updateDto.setTitle("第1话（修）");
        assertThat(itemController.updateProjectItem(req(), principal, 100L, 200L, updateDto)).isNull();
        ArgumentCaptor<ItemUpdateParamsBO> upCaptor = ArgumentCaptor.forClass(ItemUpdateParamsBO.class);
        verify(itemService).updateProjectItem(upCaptor.capture());
        assertThat(upCaptor.getValue().isAllowAdminOverride()).isFalse();

        assertThat(itemController.completeProjectItem(req(), principal, 100L, 200L)).isNull();
        ArgumentCaptor<ItemCompleteParamsBO> compCaptor = ArgumentCaptor.forClass(ItemCompleteParamsBO.class);
        verify(itemService).completeProjectItem(compCaptor.capture());
        assertThat(compCaptor.getValue().isAllowAdminOverride()).isFalse();

        assertThat(itemController.deleteProjectItem(req(), principal, 100L, 200L)).isNull();
        ArgumentCaptor<ItemDeleteParamsBO> delCaptor = ArgumentCaptor.forClass(ItemDeleteParamsBO.class);
        verify(itemService).deleteProjectItem(delCaptor.capture());
        assertThat(delCaptor.getValue().isAllowAdminOverride()).isFalse();

        OpenDeletionReasonDTO reasonDto = new OpenDeletionReasonDTO();
        reasonDto.setReason("重复录入");
        assertThat(itemController.createItemDeletionRequest(req(), principal, 100L, 200L, reasonDto)).isNull();
        verify(deletionRequestService).createItemRequest(100L, 200L, 10L, 20L, "重复录入", false);

        when(itemService.getProjectItemOrder(any())).thenReturn(List.of(
                ItemOrderEntryResultBO.builder().id(200L).title("第1话").build()));
        List<OpenProjectItemOrderEntryVO> order = itemController.getProjectItemOrder(principal, 100L);
        assertThat(order).containsExactly(new OpenProjectItemOrderEntryVO(200L, "第1话"));
        ArgumentCaptor<ItemOrderQueryParamsBO> orderQueryCaptor = ArgumentCaptor.forClass(ItemOrderQueryParamsBO.class);
        verify(itemService).getProjectItemOrder(orderQueryCaptor.capture());
        assertThat(orderQueryCaptor.getValue().isAllowAdminOverride()).isFalse();

        OpenProjectItemReorderDTO reorderDto = new OpenProjectItemReorderDTO();
        reorderDto.setExpectedItemIds(List.of(200L, 201L));
        reorderDto.setItemIds(List.of(201L, 200L));
        assertThat(itemController.reorderProjectItems(req(), principal, 100L, reorderDto)).isNull();
        ArgumentCaptor<ItemReorderParamsBO> reorderCaptor = ArgumentCaptor.forClass(ItemReorderParamsBO.class);
        verify(itemService).reorderProjectItems(reorderCaptor.capture());
        assertThat(reorderCaptor.getValue().isAllowAdminOverride()).isFalse();
    }

    @Test
    void updateItemTaskFlow_validatesRevisionForExistingNodeAndPassesStrictLeader() {
        OpenItemFlowUpdateDTO.OpenItemFlowNodeUpdateDTO missingRev =
                new OpenItemFlowUpdateDTO.OpenItemFlowNodeUpdateDTO();
        missingRev.setNodeId(901L);
        missingRev.setBaseTaskId(5L);
        missingRev.setSort(1);
        missingRev.setParallelSort(1);
        OpenItemFlowUpdateDTO badDto = new OpenItemFlowUpdateDTO();
        badDto.setNodes(List.of(missingRev));

        assertThatThrownBy(() -> flowController.updateItemTaskFlow(req(), principal, 200L, badDto))
                .isInstanceOf(AppException.class);

        OpenItemFlowUpdateDTO.OpenItemFlowNodeUpdateDTO existingNode =
                new OpenItemFlowUpdateDTO.OpenItemFlowNodeUpdateDTO();
        existingNode.setNodeId(901L);
        existingNode.setRevision(3L);
        existingNode.setBaseTaskId(5L);
        existingNode.setSort(1);
        existingNode.setParallelSort(1);

        OpenItemFlowUpdateDTO.OpenItemFlowNodeUpdateDTO newNode =
                new OpenItemFlowUpdateDTO.OpenItemFlowNodeUpdateDTO();
        newNode.setBaseTaskId(6L);
        newNode.setSort(2);
        newNode.setParallelSort(1);

        OpenItemFlowUpdateDTO.OpenItemFlowRemovedNodeDTO removedNode =
                new OpenItemFlowUpdateDTO.OpenItemFlowRemovedNodeDTO();
        removedNode.setNodeId(902L);
        removedNode.setRevision(0L);

        OpenItemFlowUpdateDTO dto = new OpenItemFlowUpdateDTO();
        dto.setNodes(List.of(existingNode, newNode));
        dto.setRemoved(List.of(removedNode));

        assertThat(flowController.updateItemTaskFlow(req(), principal, 200L, dto)).isNull();
        ArgumentCaptor<ItemTaskFlowUpdateParamsBO> captor = ArgumentCaptor.forClass(ItemTaskFlowUpdateParamsBO.class);
        verify(itemTaskFlowService).updateItemTaskFlow(captor.capture());
        assertThat(captor.getValue().isAllowAdminOverride()).isFalse();
        assertThat(captor.getValue().getNodes()).hasSize(2);
        assertThat(captor.getValue().getRemoved()).hasSize(1);

        OpenItemFlowUpdateDTO noRemovedDto = new OpenItemFlowUpdateDTO();
        noRemovedDto.setNodes(List.of(newNode));
        noRemovedDto.setRemoved(null);
        assertThat(flowController.updateItemTaskFlow(req(), principal, 200L, noRemovedDto)).isNull();
    }
}
