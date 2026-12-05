package online.longlian.app.usecase.notification.spec;

import online.longlian.app.pojo.bo.notification.NotificationTaskSlotBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.usecase.notification.InboxEmailCopy;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.springframework.stereotype.Component;

@Component
public class TaskCompletedNotificationSpec extends AbstractTaskInstanceNotificationSpec {

    public TaskCompletedNotificationSpec(TaskNotificationQuerySupport querySupport) {
        super(querySupport);
    }

    @Override
    public InboxNotificationKind kind() {
        return InboxNotificationKind.TASK_COMPLETED;
    }

    @Override
    public String label() {
        return "任务完成";
    }

    @Override
    public String preferenceHint() {
        return "你负责的企划中有任务完成时发送邮件。";
    }

    @Override
    protected String formatMessage(Project project, Item item, NotificationTaskSlotBO slot) {
        return TaskNotificationQuerySupport.taskTitle(project, item)
                + "的「" + InboxEmailCopy.slotLabel(slot) + "」已完成。";
    }
}
