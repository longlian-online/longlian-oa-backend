package online.longlian.app.scheduled.task;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import online.longlian.app.infra.outbox.OutboxDispatcher;
import online.longlian.app.infra.storage.ResourceDeprecationService;
import online.longlian.app.infra.storage.UnboundResourceCleanupService;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(OutputCaptureExtension.class)
class ScheduledTaskImplementationsTest {

    @Test
    void shouldDescribeAndLogHeartbeat(CapturedOutput output) {
        HeartbeatTask task = new HeartbeatTask();
        LocalDateTime executeTime = LocalDateTime.of(2026, 9, 30, 12, 0);

        assertThat(task.getDefinition().getTaskName()).isEqualTo("heartbeat");
        assertThat(task.getDefinition().getDescription()).contains("心跳检测");
        assertThat(task.getDefinition()).isSameAs(task.getDefinition());
        task.execute(executeTime);

        assertThat(output).contains("已完成定时任务调度链路心跳检测")
                .contains("业务执行时间=2026-09-30T12:00");
    }

    @Test
    void shouldNotDispatchOutboxWhenDisabled() {
        OutboxDispatcher dispatcher = mock(OutboxDispatcher.class);
        OutboxDispatchTask task = new OutboxDispatchTask(dispatcher, false);
        LocalDateTime executeTime = LocalDateTime.of(2026, 10, 23, 1, 2, 3);

        assertThat(task.getDefinition().getTaskName()).isEqualTo("outbox-dispatch");
        assertThat(task.getDefinition().getCronExpression()).isEqualTo("0/15 * * * * ?");
        task.execute(executeTime);

        verifyNoInteractions(dispatcher);
    }

    @Test
    void shouldDispatchOutboxWithTheGivenExecuteTimeWhenEnabled() {
        OutboxDispatcher dispatcher = mock(OutboxDispatcher.class);
        OutboxDispatchTask task = new OutboxDispatchTask(dispatcher, true);
        LocalDateTime executeTime = LocalDateTime.of(2026, 10, 23, 1, 2, 3);

        task.execute(executeTime);

        verify(dispatcher).dispatch(executeTime);
    }

    @Test
    void shouldDeprecateUnreferencedResourcesWithTheGivenExecuteTime() {
        ResourceDeprecationService deprecationService = mock(ResourceDeprecationService.class);
        ResourceDeprecationTask task = new ResourceDeprecationTask(deprecationService);
        LocalDateTime executeTime = LocalDateTime.of(2026, 11, 7, 3, 4, 5);

        assertThat(task.getDefinition().getTaskName()).isEqualTo("resource-deprecation");
        assertThat(task.getDefinition().getCronExpression()).isEqualTo("0 0 3 ? * SUN");
        task.execute(executeTime);

        verify(deprecationService).deprecateUnreferenced(executeTime);
    }

    @Test
    void shouldCleanupUnboundResourcesWithTheGivenExecuteTime() {
        UnboundResourceCleanupService cleanupService = mock(UnboundResourceCleanupService.class);
        UnboundResourceCleanupTask task = new UnboundResourceCleanupTask(cleanupService);
        LocalDateTime executeTime = LocalDateTime.of(2026, 12, 18, 3, 0, 0);

        assertThat(task.getDefinition().getTaskName()).isEqualTo("resource-cleanup");
        assertThat(task.getDefinition().getDescription()).isEqualTo("回收过期的未绑定和已废弃文件");
        assertThat(task.getDefinition().getCronExpression()).isEqualTo("0 0 * * * ?");
        task.execute(executeTime);

        verify(cleanupService).cleanup(executeTime);
    }

}
