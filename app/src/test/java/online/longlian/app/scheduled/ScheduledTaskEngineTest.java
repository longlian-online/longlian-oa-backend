package online.longlian.app.scheduled;

import online.longlian.app.pojo.bo.common.ScheduledTaskDefinitionBO;
import online.longlian.app.common.security.CurrentUserContext;
import online.longlian.app.infra.lock.LockService;
import online.longlian.app.infra.scheduled.ScheduledTaskLogService;
import online.longlian.common.enumeration.ScheduledTaskStatus;
import online.longlian.common.enumeration.TriggerSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.Trigger;
import org.springframework.scheduling.support.CronTrigger;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class ScheduledTaskEngineTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-09-29T02:00:00Z"), ZoneOffset.UTC);

    @Mock
    private TaskScheduler taskScheduler;
    @Mock
    private ApplicationContext applicationContext;
    @Mock
    private CurrentUserContext currentUserContext;
    @Mock
    private ScheduledTaskLogService taskLogService;
    @Mock
    private LockService lockService;

    @Test
    void shouldUseWatchdogLockForScheduledTask() {
        ScheduledTask task = mock(ScheduledTask.class);
        ScheduledTaskDefinitionBO definition = new ScheduledTaskDefinitionBO(
                "long-running", "执行长时间运行任务", null, false);
        LockService.Lock lock = mock(LockService.Lock.class);
        when(task.getDefinition()).thenReturn(definition);
        when(applicationContext.getBeansOfType(ScheduledTask.class)).thenReturn(Map.of("longRunningTask", task));
        when(currentUserContext.requireUserId()).thenReturn(1L);
        when(lockService.tryAcquire("scheduled-task:long-running", 0, TimeUnit.SECONDS)).thenReturn(lock);
        when(taskLogService.insertRunningLog(eq("long-running"), any(), eq(TriggerSource.MANUAL), any(), eq(1L), any()))
                .thenReturn(1L);
        ScheduledTaskEngine engine = new ScheduledTaskEngine(
                taskScheduler, applicationContext, currentUserContext, taskLogService, lockService, CLOCK);
        org.springframework.test.util.ReflectionTestUtils.setField(
                engine, "shutdownTimeout", java.time.Duration.ofSeconds(5));
        engine.start();
        engine.trigger("long-running", LocalDateTime.now(CLOCK));

        verify(lockService).tryAcquire("scheduled-task:long-running", 0, TimeUnit.SECONDS);
        verify(task, times(2)).getDefinition();
    }

    @Test
    void shouldRejectMissingDefinition() {
        ScheduledTask missingDefinitionTask = mock(ScheduledTask.class);
        when(applicationContext.getBeansOfType(ScheduledTask.class))
                .thenReturn(Map.of("missingDefinitionTask", missingDefinitionTask));
        ScheduledTaskEngine missingDefinitionEngine = new ScheduledTaskEngine(
                taskScheduler, applicationContext, currentUserContext, taskLogService, lockService, CLOCK);

        assertThatThrownBy(missingDefinitionEngine::start)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("任务定义不能为空")
                .hasMessageContaining("missingDefinitionTask");
        verify(taskScheduler, never()).schedule(any(Runnable.class), any(CronTrigger.class));
    }

    @Test
    void shouldRejectDuplicateTaskNameBeforeScheduling() {
        ScheduledTask firstTask = mock(ScheduledTask.class);
        ScheduledTask secondTask = mock(ScheduledTask.class);
        ScheduledTaskDefinitionBO firstDefinition = new ScheduledTaskDefinitionBO(
                "duplicate-task", "第一个重复任务", "0 0/5 * * * ?", true);
        ScheduledTaskDefinitionBO secondDefinition = new ScheduledTaskDefinitionBO(
                "duplicate-task", "第二个重复任务", null, false);
        when(firstTask.getDefinition()).thenReturn(firstDefinition);
        when(secondTask.getDefinition()).thenReturn(secondDefinition);
        when(applicationContext.getBeansOfType(ScheduledTask.class)).thenReturn(Map.of(
                "firstTask", firstTask,
                "secondTask", secondTask));
        ScheduledTaskEngine engine = new ScheduledTaskEngine(
                taskScheduler, applicationContext, currentUserContext, taskLogService, lockService, CLOCK);

        assertThatThrownBy(engine::start)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("任务标识重复")
                .hasMessageContaining("duplicate-task");
        assertThat(engine.isRunning()).isFalse();
        verify(taskScheduler, never()).schedule(any(Runnable.class), any(CronTrigger.class));
    }

    @Test
    void shouldRejectInvalidCronBeforeRegisteringAnyTask() {
        ScheduledTask validTask = mock(ScheduledTask.class);
        ScheduledTask invalidTask = mock(ScheduledTask.class);
        when(validTask.getDefinition()).thenReturn(new ScheduledTaskDefinitionBO(
                "valid-task", "有效任务", "0 0/5 * * * ?", true));
        when(invalidTask.getDefinition()).thenAnswer(invocation -> new ScheduledTaskDefinitionBO(
                "invalid-task", "无效任务", "invalid", true));
        Map<String, ScheduledTask> beans = new LinkedHashMap<>();
        beans.put("validTask", validTask);
        beans.put("invalidTask", invalidTask);
        when(applicationContext.getBeansOfType(ScheduledTask.class)).thenReturn(beans);
        ScheduledTaskEngine engine = new ScheduledTaskEngine(
                taskScheduler, applicationContext, currentUserContext, taskLogService, lockService, CLOCK);

        assertThatThrownBy(engine::start)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cron 表达式无效")
                .hasMessageContaining("invalid-task");
        assertThat(engine.getRegisteredTasks()).isEmpty();
        verifyNoInteractions(taskScheduler);
    }

    @Test
    void shouldRegisterAndExecuteEnabledCronTask(CapturedOutput output) {
        ScheduledTask task = mock(ScheduledTask.class);
        ScheduledTaskDefinitionBO definition = new ScheduledTaskDefinitionBO(
                "cron-task", "执行自动调度任务", "0 0/5 * * * ?", true);
        LockService.Lock lock = mock(LockService.Lock.class);
        ArgumentCaptor<Runnable> runnableCaptor = ArgumentCaptor.forClass(Runnable.class);
        when(task.getDefinition()).thenReturn(definition);
        when(applicationContext.getBeansOfType(ScheduledTask.class)).thenReturn(Map.of("cronTask", task));
        when(lockService.tryAcquire("scheduled-task:cron-task", 0, TimeUnit.SECONDS)).thenReturn(lock);
        when(taskLogService.insertRunningLog(eq("cron-task"), eq(LocalDateTime.now(CLOCK)),
                eq(TriggerSource.SCHEDULED), any(), isNull(), any())).thenReturn(1L);
        ScheduledTaskEngine engine = new ScheduledTaskEngine(
                taskScheduler, applicationContext, currentUserContext, taskLogService, lockService, CLOCK);

        engine.start();
        verify(taskScheduler).schedule(runnableCaptor.capture(), any(Trigger.class));
        runnableCaptor.getValue().run();

        verify(task).execute(LocalDateTime.now(CLOCK));
        verify(taskLogService).updateLog(1L, ScheduledTaskStatus.SUCCESS, null,
                LocalDateTime.now(CLOCK), 0L);
        assertThat(output)
                .doesNotContain("开始执行定时任务")
                .doesNotContain("定时任务执行成功");

        engine.stop();
        runnableCaptor.getValue().run();
        verify(task, times(1)).execute(LocalDateTime.now(CLOCK));
    }

    @Test
    void shouldSkipTaskWhenDistributedLockIsUnavailable(CapturedOutput output) {
        ScheduledTask task = mock(ScheduledTask.class);
        ScheduledTaskDefinitionBO definition = new ScheduledTaskDefinitionBO(
                "locked-task", "执行互斥任务", null, false);
        when(task.getDefinition()).thenReturn(definition);
        when(applicationContext.getBeansOfType(ScheduledTask.class)).thenReturn(Map.of("lockedTask", task));
        when(lockService.tryAcquire("scheduled-task:locked-task", 0, TimeUnit.SECONDS)).thenReturn(null);
        ScheduledTaskEngine engine = new ScheduledTaskEngine(
                taskScheduler, applicationContext, currentUserContext, taskLogService, lockService, CLOCK);

        engine.start();
        engine.trigger("locked-task", LocalDateTime.now(CLOCK));

        verify(task, never()).execute(any());
        verifyNoInteractions(taskLogService);
        assertThat(output).contains("其他实例可能正在执行，未获得分布式锁");
    }

    @Test
    void shouldRecordFailedExecutionWithoutCurrentUser(CapturedOutput output) {
        ScheduledTask task = mock(ScheduledTask.class);
        ScheduledTaskDefinitionBO definition = new ScheduledTaskDefinitionBO(
                "failed-task", "执行失败任务", null, false);
        LockService.Lock lock = mock(LockService.Lock.class);
        LocalDateTime executeTime = LocalDateTime.now(CLOCK);
        when(task.getDefinition()).thenReturn(definition);
        when(applicationContext.getBeansOfType(ScheduledTask.class)).thenReturn(Map.of("failedTask", task));
        when(currentUserContext.requireUserId()).thenThrow(new IllegalStateException("no current user"));
        when(lockService.tryAcquire("scheduled-task:failed-task", 0, TimeUnit.SECONDS)).thenReturn(lock);
        when(taskLogService.insertRunningLog(eq("failed-task"), eq(executeTime),
                eq(TriggerSource.MANUAL), any(), isNull(), any())).thenReturn(1L);
        doThrow(new IllegalStateException("execution failed")).when(task).execute(executeTime);
        ScheduledTaskEngine engine = new ScheduledTaskEngine(
                taskScheduler, applicationContext, currentUserContext, taskLogService, lockService, CLOCK);

        engine.start();
        engine.trigger("failed-task", executeTime);

        verify(taskLogService).updateLog(1L, ScheduledTaskStatus.FAILED,
                "IllegalStateException: execution failed", executeTime, 0L);
        assertThat(output)
                .contains("定时任务执行失败：执行失败任务（failed-task）")
                .contains("触发方式=手动触发");
    }

    @Test
    void shouldRejectManualTriggerAfterShutdown(CapturedOutput output) {
        ScheduledTask task = mock(ScheduledTask.class);
        ScheduledTaskDefinitionBO definition = new ScheduledTaskDefinitionBO(
                "shutdown-task", "执行停机测试任务", null, false);
        when(task.getDefinition()).thenReturn(definition);
        when(applicationContext.getBeansOfType(ScheduledTask.class)).thenReturn(Map.of("shutdownTask", task));
        ScheduledTaskEngine engine = new ScheduledTaskEngine(
                taskScheduler, applicationContext, currentUserContext, taskLogService, lockService, CLOCK);

        engine.start();
        engine.stop();
        engine.trigger("shutdown-task", LocalDateTime.now(CLOCK));

        verifyNoInteractions(lockService, taskLogService);
        assertThat(output).contains("系统正在关闭，拒绝手动触发定时任务：执行停机测试任务（shutdown-task）");
    }

    @Test
    void shouldWaitForRunningTaskDuringGracefulShutdown(CapturedOutput output) throws Exception {
        java.util.concurrent.CountDownLatch started = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        ScheduledTask task = mock(ScheduledTask.class);
        ScheduledTaskDefinitionBO definition = new ScheduledTaskDefinitionBO(
                "graceful-task", "执行优雅停机任务", null, false);
        LockService.Lock lock = mock(LockService.Lock.class);
        when(task.getDefinition()).thenReturn(definition);
        when(applicationContext.getBeansOfType(ScheduledTask.class)).thenReturn(Map.of("gracefulTask", task));
        when(lockService.tryAcquire("scheduled-task:graceful-task", 0, TimeUnit.SECONDS)).thenReturn(lock);
        when(taskLogService.insertRunningLog(eq("graceful-task"), any(), eq(TriggerSource.MANUAL), any(), any(), any()))
                .thenReturn(1L);
        org.mockito.Mockito.doAnswer(inv -> {
            started.countDown();
            release.await(5, TimeUnit.SECONDS);
            return null;
        }).when(task).execute(any());

        ScheduledTaskEngine engine = new ScheduledTaskEngine(
                taskScheduler, applicationContext, currentUserContext, taskLogService, lockService, CLOCK);
        org.springframework.test.util.ReflectionTestUtils.setField(
                engine, "shutdownTimeout", java.time.Duration.ofSeconds(5));
        engine.start();

        Thread worker = new Thread(() -> engine.trigger("graceful-task", LocalDateTime.now(CLOCK)));
        worker.start();
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        Thread releaser = new Thread(() -> {
            try {
                Thread.sleep(50);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            release.countDown();
        });
        releaser.start();

        engine.stop();
        worker.join(5000);
        releaser.join(5000);
        assertThat(output).contains("定时任务已在系统关闭前执行完成").contains("优雅关闭完成，共等待 1 个运行中的任务");
    }

    @Test
    void shouldHandleTimeoutAndInterruptDuringGracefulShutdown(CapturedOutput output) throws Exception {
        java.util.concurrent.CountDownLatch started1 = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release1 = new java.util.concurrent.CountDownLatch(1);
        ScheduledTask task = mock(ScheduledTask.class);
        when(task.getDefinition()).thenReturn(new ScheduledTaskDefinitionBO("slow-task", "慢任务", null, false));
        when(applicationContext.getBeansOfType(ScheduledTask.class)).thenReturn(Map.of("slowTask", task));
        LockService.Lock lock = mock(LockService.Lock.class);
        when(lockService.tryAcquire("scheduled-task:slow-task", 0, TimeUnit.SECONDS)).thenReturn(lock);
        when(taskLogService.insertRunningLog(eq("slow-task"), any(), eq(TriggerSource.MANUAL), any(), any(), any()))
                .thenReturn(1L);
        org.mockito.Mockito.doAnswer(inv -> {
            started1.countDown();
            release1.await(5, TimeUnit.SECONDS);
            return null;
        }).when(task).execute(any());

        // 1. Timeout path (thread still alive after deadline)
        ScheduledTaskEngine timeoutEngine = new ScheduledTaskEngine(
                taskScheduler, applicationContext, currentUserContext, taskLogService, lockService, CLOCK);
        org.springframework.test.util.ReflectionTestUtils.setField(
                timeoutEngine, "shutdownTimeout", java.time.Duration.ofMillis(1));
        timeoutEngine.start();
        Thread w1 = new Thread(() -> timeoutEngine.trigger("slow-task", LocalDateTime.now(CLOCK)));
        w1.start();
        assertThat(started1.await(5, TimeUnit.SECONDS)).isTrue();
        timeoutEngine.stop();
        release1.countDown();
        w1.join(5000);
        assertThat(output).contains("定时任务未能在停机超时时间内完成");

        // 2. Interrupted path
        java.util.concurrent.CountDownLatch started2 = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release2 = new java.util.concurrent.CountDownLatch(1);
        org.mockito.Mockito.doAnswer(inv -> {
            started2.countDown();
            release2.await(5, TimeUnit.SECONDS);
            return null;
        }).when(task).execute(any());

        ScheduledTaskEngine interruptEngine = new ScheduledTaskEngine(
                taskScheduler, applicationContext, currentUserContext, taskLogService, lockService, CLOCK);
        org.springframework.test.util.ReflectionTestUtils.setField(
                interruptEngine, "shutdownTimeout", java.time.Duration.ofSeconds(5));
        interruptEngine.start();
        Thread w2 = new Thread(() -> interruptEngine.trigger("slow-task", LocalDateTime.now(CLOCK)));
        w2.start();
        assertThat(started2.await(5, TimeUnit.SECONDS)).isTrue();
        Thread.currentThread().interrupt();
        try {
            interruptEngine.stop();
        } finally {
            Thread.interrupted();
            release2.countDown();
            w2.join(5000);
        }
        assertThat(output).contains("等待定时任务完成时被中断");
    }

    @Test
    void shouldInvokeCallbackOnSmartLifecycleStopAndExposeLifecycleMetadata() {
        ScheduledTaskEngine engine = new ScheduledTaskEngine(
                taskScheduler, applicationContext, currentUserContext, taskLogService, lockService, CLOCK);
        java.util.concurrent.atomic.AtomicBoolean callbackInvoked = new java.util.concurrent.atomic.AtomicBoolean(false);

        assertThat(engine.isAutoStartup()).isTrue();
        assertThat(engine.getPhase()).isEqualTo(Integer.MAX_VALUE - 100);
        assertThat(engine.isRunning()).isFalse();

        engine.start();
        assertThat(engine.isRunning()).isTrue();

        engine.stop(() -> callbackInvoked.set(true));

        assertThat(callbackInvoked).isTrue();
        assertThat(engine.isRunning()).isFalse();
        assertThatThrownBy(() -> engine.getTask("missing-task"))
                .isInstanceOf(online.longlian.app.common.exception.AppException.class)
                .hasMessageContaining("任务不存在");
    }

    /** Spring Framework 7 测试上下文暂停/恢复会依次调用 stop() -> start()，引擎必须取消旧调度并在恢复后重新接收触发。 */
    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void shouldCancelFuturesOnStopAndResumeTriggeringAfterRestart() {
        ScheduledTask task = mock(ScheduledTask.class);
        ScheduledTaskDefinitionBO definition = new ScheduledTaskDefinitionBO(
                "resumable-task", "可恢复定时任务", "0 0/5 * * * ?", true);
        LockService.Lock lock = mock(LockService.Lock.class);
        java.util.concurrent.ScheduledFuture firstFuture = mock(java.util.concurrent.ScheduledFuture.class);
        java.util.concurrent.ScheduledFuture secondFuture = mock(java.util.concurrent.ScheduledFuture.class);
        when(task.getDefinition()).thenReturn(definition);
        when(applicationContext.getBeansOfType(ScheduledTask.class)).thenReturn(Map.of("resumableTask", task));
        when(taskScheduler.schedule(any(Runnable.class), any(Trigger.class))).thenReturn(firstFuture, secondFuture);
        when(lockService.tryAcquire("scheduled-task:resumable-task", 0, TimeUnit.SECONDS)).thenReturn(lock);
        when(taskLogService.insertRunningLog(eq("resumable-task"), any(), eq(TriggerSource.MANUAL), any(), any(), any()))
                .thenReturn(1L);

        ScheduledTaskEngine engine = new ScheduledTaskEngine(
                taskScheduler, applicationContext, currentUserContext, taskLogService, lockService, CLOCK);

        engine.start();
        engine.start(); // 幂等：运行中重复 start 不应重复注册调度
        verify(taskScheduler, times(1)).schedule(any(Runnable.class), any(Trigger.class));

        engine.stop();
        verify(firstFuture).cancel(false);

        engine.start();
        verify(taskScheduler, times(2)).schedule(any(Runnable.class), any(Trigger.class));
        engine.trigger("resumable-task", LocalDateTime.now(CLOCK));
        verify(task, times(1)).execute(LocalDateTime.now(CLOCK));
    }
}
