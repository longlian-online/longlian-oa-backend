package online.longlian.app.common.enumeration;

/**
 * 平台系统管理端（/admin/**）接口的访问角色策略。
 */
public enum AdminRolePolicy {
    /** 公开接口（如登录、人机验证配置），无需管理员登录态 */
    PUBLIC,
    /** 任意已登录平台管理员（root 或 normal） */
    ANY_ADMIN,
    /** 仅超级管理员（root） */
    ROOT_ONLY
}
