package online.longlian.app.infra.event;

/**
 * 领域事件总线。必须在活跃事务内调用，保证业务写入与事件落库强一致。
 */
public interface DomainEventBus {

    void publish(DomainEvent event);
}
