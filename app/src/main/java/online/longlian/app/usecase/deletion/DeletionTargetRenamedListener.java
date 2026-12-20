package online.longlian.app.usecase.deletion;

import lombok.RequiredArgsConstructor;
import online.longlian.app.mapper.DeletionRequestMapper;
import online.longlian.app.pojo.bo.common.DeletionTargetRenamedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 同事务同步待审核删除申请上的企划或项目标题快照。
 */
@Component
@RequiredArgsConstructor
class DeletionTargetRenamedListener {

    private final DeletionRequestMapper deletionRequestMapper;

    @EventListener
    void onTargetRenamed(DeletionTargetRenamedEvent event) {
        deletionRequestMapper.updatePendingTargetTitle(
                event.orgId(),
                event.targetType(),
                event.targetId(),
                event.targetTitle(),
                event.updatedAt());
    }
}
