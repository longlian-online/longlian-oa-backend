package online.longlian.app.service.project;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.mapper.ProjectTaskAssigneeMapper;
import online.longlian.app.pojo.bo.workflow.basetask.BaseTaskDeletedEvent;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
class ProjectPresetCleanupListener {

    private final ProjectTaskAssigneeMapper projectTaskAssigneeMapper;

    // 清理固定分工属于弱一致副流程，在主事务提交后异步执行，避免异常或锁等待影响核心删除流程
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBaseTaskDeleted(BaseTaskDeletedEvent event) {
        if (event == null || event.baseTaskId() == null) {
            return;
        }
        try {
            projectTaskAssigneeMapper.deleteByBaseTaskId(event.baseTaskId());
        } catch (Exception e) {
            log.warn("异步清理原子任务 {} 关联的企划固定分工失败", event.baseTaskId(), e);
        }
    }
}
