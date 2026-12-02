package online.longlian.app.usecase.notification.spec;

import online.longlian.app.usecase.notification.InboxEmailCopy;

import online.longlian.app.pojo.bo.notification.NotificationTaskSlotBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.Project;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.springframework.stereotype.Component;

@Component
public class TaskAssignedNotificationSpec extends AbstractTaskInstanceNotificationSpec {

    public TaskAssignedNotificationSpec(TaskNotificationQuerySupport querySupport) {
        super(querySupport);
    }

    @Override
    public InboxNotificationKind kind() {
        return InboxNotificationKind.TASK_ASSIGNED;
    }

    @Override
    public String label() {
        return "任务分配";
    }

    @Override
    public String preferenceHint() {
        return "有任务分配给你时发送邮件。";
    }

    @Override
    protected String formatMessage(Project project, Item item, NotificationTaskSlotBO slot) {
        return TaskNotificationQuerySupport.taskTitle(project, item)
                + "的「" + InboxEmailCopy.slotLabel(slot) + "」已分配给你，无需手动领取。";
    }
}
