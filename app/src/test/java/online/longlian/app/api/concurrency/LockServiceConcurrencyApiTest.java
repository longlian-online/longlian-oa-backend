package online.longlian.app.api.concurrency;

import online.longlian.app.api.BaseApiTest;
import online.longlian.app.infra.lock.LockService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Redisson 分布式锁在虚拟线程高并发下的互斥性、可重入与 watchdog 释放回归测试。
 */
class LockServiceConcurrencyApiTest extends BaseApiTest {

    @Autowired
    private LockService lockService;

    @Test
    void shouldEnforceMutualExclusionAndCleanReleaseAcrossVirtualThreads() throws Exception {
        int workers = 12;
        String lockKey = "concurrency-test:" + nextId();
        CountDownLatch ready = new CountDownLatch(workers);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger activeHolders = new AtomicInteger();
        AtomicInteger maxActiveHolders = new AtomicInteger();
        AtomicInteger completed = new AtomicInteger();

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = new ArrayList<>(workers);
            for (int i = 0; i < workers; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                    try (LockService.Lock lock = lockService.tryAcquireOrThrow(lockKey, 10, TimeUnit.SECONDS)) {
                        assertThat(lock).isNotNull();
                        int active = activeHolders.incrementAndGet();
                        maxActiveHolders.accumulateAndGet(active, Math::max);
                        // 校验同一虚拟线程重入锁与释放
                        try (LockService.Lock reentrant = lockService.tryAcquire(lockKey, 1, TimeUnit.SECONDS)) {
                            assertThat(reentrant).isNotNull();
                            completed.incrementAndGet();
                        }
                        activeHolders.decrementAndGet();
                    }
                    return null;
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<?> future : futures) {
                future.get(15, TimeUnit.SECONDS);
            }
        }

        assertThat(maxActiveHolders.get()).isEqualTo(1);
        assertThat(activeHolders.get()).isZero();
        assertThat(completed.get()).isEqualTo(workers);
    }
}
