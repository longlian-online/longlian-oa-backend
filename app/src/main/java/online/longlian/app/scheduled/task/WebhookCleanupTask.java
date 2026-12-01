package online.longlian.app.scheduled.task;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.properties.WebhookProperties;
import online.longlian.app.mapper.DomainEventMapper;
import online.longlian.app.mapper.WebhookDeliveryMapper;
import online.longlian.app.pojo.bo.common.ScheduledTaskDefinitionBO;
import online.longlian.app.pojo.entity.DomainEvent;
import online.longlian.app.pojo.entity.WebhookDelivery;
import online.longlian.app.scheduled.ScheduledTask;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Webhook 投递记录与领域事件保留期清理任务。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WebhookCleanupTask implements ScheduledTask {

    private final WebhookDeliveryMapper deliveryMapper;
    private final DomainEventMapper domainEventMapper;
    private final WebhookProperties properties;

    @Override
    public ScheduledTaskDefinitionBO getDefinition() {
        return new ScheduledTaskDefinitionBO(
                "webhook-delivery-cleanup",
                "清理超过保留期的 Webhook 投递记录与领域事件",
                "0 30 4 * * *",
                true
        );
    }

    @Override
    public void execute(LocalDateTime executeTime) {
        LocalDateTime expireBefore = executeTime.minusDays(properties.getRetentionDays());
        int deletedDeliveries = deliveryMapper.delete(new LambdaQueryWrapper<WebhookDelivery>()
                .lt(WebhookDelivery::getCreatedAt, expireBefore));
        int deletedEvents = domainEventMapper.delete(new LambdaQueryWrapper<DomainEvent>()
                .lt(DomainEvent::getCreatedAt, expireBefore));
        log.info("Webhook 历史数据清理完成 | expireBefore={} | deliveries={} | events={}",
                expireBefore, deletedDeliveries, deletedEvents);
    }
}
