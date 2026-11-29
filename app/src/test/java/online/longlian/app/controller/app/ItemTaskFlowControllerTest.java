package online.longlian.app.controller.app;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.pojo.dto.app.ItemTaskFlowNodeUpdateDTO;
import online.longlian.app.pojo.dto.app.ItemTaskFlowUpdateDTO;
import online.longlian.app.service.workflow.flow.ItemTaskFlowService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(MockitoExtension.class)
class ItemTaskFlowControllerTest {

    @Mock
    private ItemTaskFlowService itemTaskFlowService;

    @Test
    void shouldRejectNonNumericOrBlankRevision() {
        ItemTaskFlowController controller = new ItemTaskFlowController(itemTaskFlowService);
        SessionContext ctx = new SessionContext(1L, 10L);

        ItemTaskFlowNodeUpdateDTO badRev = new ItemTaskFlowNodeUpdateDTO();
        badRev.setId(1L);
        badRev.setBaseTaskId(2L);
        badRev.setSort(1);
        badRev.setParallelSort(1);
        badRev.setRevision("not-a-number");
        ItemTaskFlowUpdateDTO dto1 = new ItemTaskFlowUpdateDTO();
        dto1.setNodes(List.of(badRev));
        assertThatThrownBy(() -> controller.updateItemTaskFlow(ctx, 1L, dto1))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        ItemTaskFlowNodeUpdateDTO blankRev = new ItemTaskFlowNodeUpdateDTO();
        blankRev.setId(1L);
        blankRev.setBaseTaskId(2L);
        blankRev.setSort(1);
        blankRev.setParallelSort(1);
        blankRev.setRevision("  ");
        ItemTaskFlowUpdateDTO dto2 = new ItemTaskFlowUpdateDTO();
        dto2.setNodes(List.of(blankRev));
        assertThatThrownBy(() -> controller.updateItemTaskFlow(ctx, 1L, dto2))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());
    }
}
