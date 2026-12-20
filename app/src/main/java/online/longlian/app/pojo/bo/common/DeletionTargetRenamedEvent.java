package online.longlian.app.pojo.bo.common;

import online.longlian.common.enumeration.DeletionTargetType;

import java.time.LocalDateTime;

/**
 * 企划或项目改名事件：同事务同步待审核删除申请上的标题快照。
 */
public record DeletionTargetRenamedEvent(
        Long orgId,
        DeletionTargetType targetType,
        Long targetId,
        String targetTitle,
        LocalDateTime updatedAt) {
}
