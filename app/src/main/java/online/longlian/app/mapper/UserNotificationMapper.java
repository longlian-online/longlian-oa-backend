package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.pojo.entity.UserNotification;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;

/**
 * 站内通知表 Mapper 接口
 */
@Mapper
public interface UserNotificationMapper extends BaseMapper<UserNotification> {

    default int markUnreadBySource(Long orgId, Long recipientUserId,
                                   InboxNotificationKind kind, Long sourceId,
                                   LocalDateTime readAt) {
        return update(null, new LambdaUpdateWrapper<UserNotification>()
                .eq(UserNotification::getOrgId, orgId)
                .eq(UserNotification::getRecipientUserId, recipientUserId)
                .eq(UserNotification::getKind, kind)
                .eq(UserNotification::getSourceId, sourceId)
                .isNull(UserNotification::getReadAt)
                .set(UserNotification::getReadAt, readAt)
                .set(UserNotification::getUpdatedAt, readAt));
    }
}
