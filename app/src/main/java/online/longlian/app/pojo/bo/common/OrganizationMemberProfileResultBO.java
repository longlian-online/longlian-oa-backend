package online.longlian.app.pojo.bo.common;

/**
 * 当前组织里可被选为任务归属人的启用组员。
 */
public record OrganizationMemberProfileResultBO(Long userId, String nickname, Boolean projectMember) {

    public OrganizationMemberProfileResultBO(Long userId, String nickname) {
        this(userId, nickname, null);
    }
}
