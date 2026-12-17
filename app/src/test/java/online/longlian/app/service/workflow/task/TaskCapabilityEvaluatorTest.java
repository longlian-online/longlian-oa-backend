package online.longlian.app.service.workflow.task;

import online.longlian.app.pojo.bo.workflow.task.TaskInstanceCapabilitiesBO;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.common.enumeration.TaskInstanceStatus;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TaskCapabilityEvaluatorTest {

    @Test
    void shouldEvaluateStageUnlockAndManagerCapabilities() {
        ItemTaskNode stage1 = ItemTaskNode.builder().id(1L).sort(1).build();
        ItemTaskNode stage2 = ItemTaskNode.builder().id(2L).sort(2).build();
        ItemTaskNode stage3 = ItemTaskNode.builder().id(3L).sort(3).build();

        TaskInstance inst1 = TaskInstance.builder()
                .id(101L).itemTaskNodeId(1L).status(TaskInstanceStatus.COMPLETED).assigneeId(10L).revision(1L).build();
        TaskInstance inst2 = TaskInstance.builder()
                .id(102L).itemTaskNodeId(2L).status(TaskInstanceStatus.CLAIMED).assigneeId(20L).revision(2L).build();
        TaskInstance inst3 = TaskInstance.builder()
                .id(103L).itemTaskNodeId(3L).status(TaskInstanceStatus.PENDING).revision(0L).build();

        // 紧邻下一阶段执行人（userId=20）：可打回 inst1，可提交/暂存/放弃 inst2，不可代提交 inst3
        Map<Long, TaskInstanceCapabilitiesBO> nextAssigneeCaps = TaskCapabilityEvaluator.evaluateAll(
                List.of(stage1, stage2, stage3), List.of(inst1, inst2, inst3), 20L, false);

        TaskInstanceCapabilitiesBO cap1For20 = nextAssigneeCaps.get(101L);
        assertThat(cap1For20.canReject()).isTrue();
        assertThat(cap1For20.canReset()).isFalse();

        TaskInstanceCapabilitiesBO cap2For20 = nextAssigneeCaps.get(102L);
        assertThat(cap2For20.canSubmit()).isTrue();
        assertThat(cap2For20.canSaveDraft()).isTrue();
        assertThat(cap2For20.canAbandon()).isTrue();
        assertThat(cap2For20.canCancelClaim()).isFalse();

        TaskInstanceCapabilitiesBO cap3For20 = nextAssigneeCaps.get(103L);
        assertThat(cap3For20.canClaim()).isTrue();
        assertThat(cap3For20.canAssign()).isFalse();
        assertThat(cap3For20.canProxySubmit()).isFalse();

        // 企划管理者（userId=99）：可打回 inst1、可取消接取 inst2、可分配 inst3（但因 stage2 未完成不可代提交 inst3）
        Map<Long, TaskInstanceCapabilitiesBO> managerCaps = TaskCapabilityEvaluator.evaluateAll(
                List.of(stage1, stage2, stage3), List.of(inst1, inst2, inst3), 99L, true);

        assertThat(managerCaps.get(101L).canReject()).isTrue();
        assertThat(managerCaps.get(102L).canCancelClaim()).isTrue();
        assertThat(managerCaps.get(102L).canSubmit()).isFalse();
        assertThat(managerCaps.get(103L).canAssign()).isTrue();
        assertThat(managerCaps.get(103L).canProxySubmit()).isFalse();
    }

    @Test
    void shouldBlockRejectAndCancelWhenLaterStageCompleted() {
        ItemTaskNode stage1 = ItemTaskNode.builder().id(1L).sort(1).build();
        ItemTaskNode stage2 = ItemTaskNode.builder().id(2L).sort(2).build();
        ItemTaskNode stage3 = ItemTaskNode.builder().id(3L).sort(3).build();

        TaskInstance inst1 = TaskInstance.builder()
                .id(101L).itemTaskNodeId(1L).status(TaskInstanceStatus.COMPLETED).assigneeId(10L).revision(1L).build();
        TaskInstance inst2 = TaskInstance.builder()
                .id(102L).itemTaskNodeId(2L).status(TaskInstanceStatus.COMPLETED).assigneeId(20L).revision(1L).build();
        TaskInstance inst3 = TaskInstance.builder()
                .id(103L).itemTaskNodeId(3L).status(TaskInstanceStatus.PENDING).revision(0L).build();

        Map<Long, TaskInstanceCapabilitiesBO> managerCaps = TaskCapabilityEvaluator.evaluateAll(
                List.of(stage1, stage2, stage3), List.of(inst1, inst2, inst3), 99L, true);

        // stage2 已完成，因此 stage1 禁止打回；stage2 仍可打回；stage3 前置全完成因此管理者可代提交
        assertThat(managerCaps.get(101L).canReject()).isFalse();
        assertThat(managerCaps.get(102L).canReject()).isTrue();
        assertThat(managerCaps.get(103L).canProxySubmit()).isTrue();

        // 原执行人 userId=10 仍可重置自己已完成的 inst1
        Map<Long, TaskInstanceCapabilitiesBO> assigneeCaps = TaskCapabilityEvaluator.evaluateAll(
                List.of(stage1, stage2, stage3), List.of(inst1, inst2, inst3), 10L, false);
        assertThat(assigneeCaps.get(101L).canReset()).isTrue();
        assertThat(assigneeCaps.get(101L).canReject()).isFalse();
    }
}
