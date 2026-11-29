package online.longlian.app.service.workflow.flow;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ItemTaskFlowEditPlannerCoverageTest {

    private static ItemTaskFlowEditPlanner.CurrentNode cur(long id, long baseTaskId) {
        return new ItemTaskFlowEditPlanner.CurrentNode(
                id, baseTaskId, "N" + id, id * 10, 1L,
                online.longlian.common.enumeration.TaskInstanceStatus.PENDING, null, 0);
    }

    @Test
    void planRejectsEmptyDuplicateOverlapLongNameAndInvalidSort() {
        var c1 = cur(1L, 100L);
        var c2 = cur(2L, 101L);

        // empty desired (line 78)
        assertThatThrownBy(() -> ItemTaskFlowEditPlanner.plan(List.of(c1), List.of(), List.of()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        // duplicate current id (line 86)
        assertThatThrownBy(() -> ItemTaskFlowEditPlanner.plan(
                List.of(c1, c1),
                List.of(new ItemTaskFlowEditPlanner.DesiredNode(1L, 100L, 1, 1, "A", 1L)),
                List.of()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.OPERATION_FAIL.getCode());

        // duplicate desired id (line 96)
        assertThatThrownBy(() -> ItemTaskFlowEditPlanner.plan(
                List.of(c1),
                List.of(
                        new ItemTaskFlowEditPlanner.DesiredNode(1L, 100L, 1, 1, "A", 1L),
                        new ItemTaskFlowEditPlanner.DesiredNode(1L, 100L, 2, 1, "B", 1L)),
                List.of()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        // duplicate removed id (line 106)
        assertThatThrownBy(() -> ItemTaskFlowEditPlanner.plan(
                List.of(c1, c2),
                List.of(new ItemTaskFlowEditPlanner.DesiredNode(1L, 100L, 1, 1, "A", 1L)),
                List.of(
                        new ItemTaskFlowEditPlanner.RemovedNode(2L, 1L),
                        new ItemTaskFlowEditPlanner.RemovedNode(2L, 1L))))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        // overlap between desired and removed (line 127)
        assertThatThrownBy(() -> ItemTaskFlowEditPlanner.plan(
                List.of(c1),
                List.of(new ItemTaskFlowEditPlanner.DesiredNode(1L, 100L, 1, 1, "A", 1L)),
                List.of(new ItemTaskFlowEditPlanner.RemovedNode(1L, 1L))))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        // name > 100 chars (line 195)
        String longName = "a".repeat(101);
        assertThatThrownBy(() -> ItemTaskFlowEditPlanner.plan(
                List.of(c1),
                List.of(new ItemTaskFlowEditPlanner.DesiredNode(1L, 100L, 1, 1, longName, 1L)),
                List.of()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        // invalid sort < 1 (line 221)
        assertThatThrownBy(() -> ItemTaskFlowEditPlanner.plan(
                List.of(c1),
                List.of(new ItemTaskFlowEditPlanner.DesiredNode(1L, 100L, 0, 1, "A", 1L)),
                List.of()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());
    }
}
