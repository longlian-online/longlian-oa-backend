package online.longlian.app.service.project;

import lombok.RequiredArgsConstructor;
import online.longlian.app.mapper.ProjectTaskAssigneeMapper;
import online.longlian.app.pojo.bo.workflow.basetask.BaseTaskDeletedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class ProjectPresetCleanupListener {

    private final ProjectTaskAssigneeMapper projectTaskAssigneeMapper;

    @EventListener
    public void onBaseTaskDeleted(BaseTaskDeletedEvent event) {
        if (event != null && event.baseTaskId() != null) {
            projectTaskAssigneeMapper.deleteByBaseTaskId(event.baseTaskId());
        }
    }
}
