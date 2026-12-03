package online.longlian.app.infra.lock;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LockServiceTest {

    @Mock
    private RedissonClient redissonClient;
    @Mock
    private RLock rlock;

    private LockService lockService;

    @BeforeEach
    void setUp() {
        lockService = new LockService(redissonClient);
    }

    @Test
    void shouldAcquireLockWithPrefixAndReleaseWhenHeldByCurrentThread() {
        when(redissonClient.getLock("longlian:lock:task:1")).thenReturn(rlock);
        when(rlock.isHeldByCurrentThread()).thenReturn(true);

        try (LockService.Lock lock = lockService.acquire("task:1", 5, TimeUnit.SECONDS)) {
            assertThat(lock).isNotNull();
            verify(rlock).lock(5, TimeUnit.SECONDS);
        }

        verify(rlock).unlock();
    }

    @Test
    void shouldNotUnlockOnCloseWhenNotHeldByCurrentThread() {
        when(redissonClient.getLock("longlian:lock:task:2")).thenReturn(rlock);
        when(rlock.isHeldByCurrentThread()).thenReturn(false);

        try (LockService.Lock lock = lockService.acquire("task:2", 5, TimeUnit.SECONDS)) {
            assertThat(lock).isNotNull();
        }

        verify(rlock, never()).unlock();
    }

    @Test
    void shouldReturnLockWhenTryAcquireWithLeaseSucceeds() throws InterruptedException {
        when(redissonClient.getLock("longlian:lock:key")).thenReturn(rlock);
        when(rlock.tryLock(1, 5, TimeUnit.SECONDS)).thenReturn(true);
        when(rlock.isHeldByCurrentThread()).thenReturn(true);

        try (LockService.Lock lock = lockService.tryAcquire("key", 1, 5, TimeUnit.SECONDS)) {
            assertThat(lock).isNotNull();
        }

        verify(rlock).unlock();
    }

    @Test
    void shouldReturnNullWhenTryAcquireWithLeaseFails() throws InterruptedException {
        when(redissonClient.getLock("longlian:lock:key")).thenReturn(rlock);
        when(rlock.tryLock(1, 5, TimeUnit.SECONDS)).thenReturn(false);

        assertThat(lockService.tryAcquire("key", 1, 5, TimeUnit.SECONDS)).isNull();
    }

    @Test
    void shouldRestoreInterruptFlagAndReturnNullWhenTryAcquireWithLeaseInterrupted() throws InterruptedException {
        when(redissonClient.getLock("longlian:lock:key")).thenReturn(rlock);
        when(rlock.tryLock(1, 5, TimeUnit.SECONDS)).thenThrow(new InterruptedException("interrupted"));

        try {
            assertThat(lockService.tryAcquire("key", 1, 5, TimeUnit.SECONDS)).isNull();
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void shouldReturnLockWhenWatchdogTryAcquireSucceeds() throws InterruptedException {
        when(redissonClient.getLock("longlian:lock:key")).thenReturn(rlock);
        when(rlock.tryLock(2, TimeUnit.SECONDS)).thenReturn(true);
        when(rlock.isHeldByCurrentThread()).thenReturn(true);

        try (LockService.Lock lock = lockService.tryAcquire("key", 2, TimeUnit.SECONDS)) {
            assertThat(lock).isNotNull();
        }

        verify(rlock).unlock();
    }

    @Test
    void shouldReturnNullWhenWatchdogTryAcquireFails() throws InterruptedException {
        when(redissonClient.getLock("longlian:lock:key")).thenReturn(rlock);
        when(rlock.tryLock(2, TimeUnit.SECONDS)).thenReturn(false);

        assertThat(lockService.tryAcquire("key", 2, TimeUnit.SECONDS)).isNull();
    }

    @Test
    void shouldRestoreInterruptFlagAndReturnNullWhenWatchdogTryAcquireInterrupted() throws InterruptedException {
        when(redissonClient.getLock("longlian:lock:key")).thenReturn(rlock);
        when(rlock.tryLock(2, TimeUnit.SECONDS)).thenThrow(new InterruptedException("interrupted"));

        try {
            assertThat(lockService.tryAcquire("key", 2, TimeUnit.SECONDS)).isNull();
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void shouldReturnLockWhenTryAcquireOrThrowWithLeaseSucceeds() throws InterruptedException {
        when(redissonClient.getLock("longlian:lock:key")).thenReturn(rlock);
        when(rlock.tryLock(1, 5, TimeUnit.SECONDS)).thenReturn(true);

        LockService.Lock result = lockService.tryAcquireOrThrow("key", 1, 5, TimeUnit.SECONDS);

        assertThat(result).isNotNull();
    }

    @Test
    void shouldReturnLockWhenWatchdogTryAcquireOrThrowSucceeds() throws InterruptedException {
        when(redissonClient.getLock("longlian:lock:key")).thenReturn(rlock);
        when(rlock.tryLock(0, TimeUnit.SECONDS)).thenReturn(true);

        LockService.Lock result = lockService.tryAcquireOrThrow("key", 0, TimeUnit.SECONDS);

        assertThat(result).isNotNull();
    }

    @Test
    void shouldThrowOperationFailWhenTryAcquireOrThrowWithLeaseFails() throws InterruptedException {
        when(redissonClient.getLock("longlian:lock:key")).thenReturn(rlock);
        when(rlock.tryLock(0, 5, TimeUnit.SECONDS)).thenReturn(false);

        assertThatThrownBy(() -> lockService.tryAcquireOrThrow("key", 0, 5, TimeUnit.SECONDS))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ResultCode.OPERATION_FAIL.getCode());
                    assertThat(ex.getMessage()).isEqualTo("操作过于频繁，请稍后再试");
                });
    }

    @Test
    void shouldThrowOperationFailWhenWatchdogTryAcquireOrThrowFails() throws InterruptedException {
        when(redissonClient.getLock("longlian:lock:key")).thenReturn(rlock);
        when(rlock.tryLock(0, TimeUnit.SECONDS)).thenReturn(false);

        assertThatThrownBy(() -> lockService.tryAcquireOrThrow("key", 0, TimeUnit.SECONDS))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ResultCode.OPERATION_FAIL.getCode());
                    assertThat(ex.getMessage()).isEqualTo("操作过于频繁，请稍后再试");
                });
    }
}
