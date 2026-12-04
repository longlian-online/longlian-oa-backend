package online.longlian.app.infra.lock;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class LockService {

    private static final String LOCK_PREFIX = "longlian:lock:";

    private final RedissonClient redissonClient;

    /**
     * 获取分布式锁，调用方必须在 try-with-resources 中使用，确保最终会调用 {@link Lock#close()} 释放锁。
     * <p>
     * 注意：此方法会一直等待直到获取到锁，可能导致线程阻塞。调用方应优先考虑使用 {@code tryAcquire} 或 {@code tryAcquireOrThrow}。
     *
     * @param key     锁的唯一标识，建议使用业务相关的前缀以便排查问题，例如 "scheduled-task:taskName"
     * @param timeout 锁的自动释放时间，防止死锁。调用方也可以通过 {@link Lock#close()} 提前释放锁
     * @param unit    时间单位
     * @return 成功获取锁返回 {@link Lock} 对象
     */
    public Lock acquire(String key, long timeout, TimeUnit unit) {
        RLock rlock = redissonClient.getLock(LOCK_PREFIX + key);
        rlock.lock(timeout, unit);
        return new Lock(rlock);
    }

    /**
     * 尝试获取固定租约的分布式锁，调用方必须在 try-with-resources 中使用，确保最终会调用 {@link Lock#close()} 释放锁。
     *
     * @param key      锁的唯一标识
     * @param waitTime 等待获取锁的时间，超过此时间仍未获取到锁则返回 {@code null}
     * @param timeout  锁的自动释放时间，防止死锁
     * @param unit     时间单位
     * @return 成功获取锁返回 {@link Lock} 对象，失败返回 {@code null}
     */
    public Lock tryAcquire(String key, long waitTime, long timeout, TimeUnit unit) {
        RLock rlock = redissonClient.getLock(LOCK_PREFIX + key);
        try {
            if (rlock.tryLock(waitTime, timeout, unit)) {
                return new Lock(rlock);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return null;
    }

    /**
     * 尝试获取由 Redisson watchdog 自动续约的分布式锁。
     * 适用于执行时间无法预估的任务，调用方关闭锁后立即释放。
     */
    public Lock tryAcquire(String key, long waitTime, TimeUnit unit) {
        RLock rlock = redissonClient.getLock(LOCK_PREFIX + key);
        try {
            if (rlock.tryLock(waitTime, unit)) {
                return new Lock(rlock);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return null;
    }

    public Lock tryAcquireOrThrow(String key, long waitTime, long timeout, TimeUnit unit) {
        return require(tryAcquire(key, waitTime, timeout, unit));
    }

    /**
     * 获取由 Redisson watchdog 续约的锁。事务时长不可预估时使用，避免固定租约先于事务结束。
     */
    public Lock tryAcquireOrThrow(String key, long waitTime, TimeUnit unit) {
        return require(tryAcquire(key, waitTime, unit));
    }

    private Lock require(Lock lock) {
        if (lock == null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "操作过于频繁，请稍后再试");
        }
        return lock;
    }

    /**
     * 分布式锁的封装类，实现了 {@link AutoCloseable} 接口，便于在 try-with-resources 语句中使用。
     */
    public static class Lock implements AutoCloseable {

        private final RLock rlock;

        Lock(RLock rlock) {
            this.rlock = rlock;
        }

        @Override
        public void close() {
            if (rlock.isHeldByCurrentThread()) {
                rlock.unlock();
            }
        }
    }
}
