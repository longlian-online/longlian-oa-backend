package online.longlian.app.common.enumeration;

/**
 * 当前请求的调用来源模式。
 */
public enum AccessMode {
    /** 普通用户会话（JWT + X-Org-Id） */
    USER_SESSION,
    /** 开放接口密钥（X-Api-Key），仅按普通成员身份执行，不放大组织管理权限 */
    OPEN_API
}
