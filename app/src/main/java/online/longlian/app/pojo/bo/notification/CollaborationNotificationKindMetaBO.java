package online.longlian.app.pojo.bo.notification;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.InboxNotificationKind;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CollaborationNotificationKindMetaBO {
    private InboxNotificationKind kind;
    private String label;
    private String hint;
}
