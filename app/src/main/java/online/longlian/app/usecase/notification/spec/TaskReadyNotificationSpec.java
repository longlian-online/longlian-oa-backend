package online.longlian.app.usecase.notification.spec;

import online.longlian.app.usecase.notification.InboxEmailCopy;

import online.longlian.app.pojo.bo.notification.NotificationTaskSlotBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.Project;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.springframework.stereotype.Component;

@Component
public class TaskReadyNotificationSpec extends AbstractTaskInstanceNotificationSpec {

    public TaskReadyNotificationSpec(TaskNotificationQuerySupport querySupport) {
        super(querySupport);
    }

    @Override
    public InboxNotificationKind kind() {
        return InboxNotificationKind.TASK_READY;
    }

    @Override
    public String label() {
        return "可以开始";
    }

    @Override
    public String preferenceHint() {
        return "你接取的任务可以提交时发送邮件。";
    }

    @Override
    protected String formatMessage(Project project, Item item, NotificationTaskSlotBO slot) {
        return TaskNotificationQuerySupport.taskTitle(project, item)
                + "的前置步骤已完成，你接取的「" + InboxEmailCopy.slotLabel(slot) + "」可以开始了。";
    }
}
