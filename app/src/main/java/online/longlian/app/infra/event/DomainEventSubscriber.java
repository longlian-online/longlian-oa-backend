package online.longlian.app.infra.event;

/**
 * 领域事件订阅者。在发布事件同一事务内被同步调用。
 */
public interface DomainEventSubscriber {

    void onEvent(DomainEvent event);
}
