package online.longlian.app.pojo.bo.project;

import java.time.LocalDateTime;

/**
 * 企划成员键集分页条目：不含头像；joinedAt 为加入企划（工坊关联）的时间。
 */
public record ProjectMemberKeysetItemBO(Long userId, String nickname, LocalDateTime joinedAt,
                                        boolean creator, boolean leader, boolean maintainer,
                                        int completedCount, LocalDateTime lastSubmittedAt) {

    public ProjectMemberKeysetItemBO(Long userId, String nickname, LocalDateTime joinedAt,
                                     boolean creator, boolean leader,
                                     int completedCount, LocalDateTime lastSubmittedAt) {
        this(userId, nickname, joinedAt, creator, leader, false, completedCount, lastSubmittedAt);
    }

    public ProjectMemberKeysetItemBO(Long userId, String nickname, LocalDateTime joinedAt,
                                     boolean creator, int completedCount, LocalDateTime lastSubmittedAt) {
        this(userId, nickname, joinedAt, creator, creator, false, completedCount, lastSubmittedAt);
    }
}
