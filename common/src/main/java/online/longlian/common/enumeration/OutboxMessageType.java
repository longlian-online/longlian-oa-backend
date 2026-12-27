package online.longlian.common.enumeration;

import lombok.AllArgsConstructor;
import lombok.Getter;
import online.longlian.common.annotation.ModelEnum;

@Getter
@AllArgsConstructor
@ModelEnum(model = "outbox_message", field = "type")
public enum OutboxMessageType implements CodeEnum {
    INBOX_EMAIL(1, "站内通知邮件"),
    ORG_WEBHOOK(2, "组织 Webhook"),
    GROUP_APPLICATION_APPROVED_EMAIL(3, "入组申请通过邮件"),
    INBOX_GROUP_EMAIL(4, "站内群发通知邮件");

    private final Integer code;
    private final String desc;
}
