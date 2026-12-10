package online.longlian.app.common.enumeration;

public enum MfaAuditAction {
    ENABLE_TOTP,
    DISABLE_2FA,
    REGENERATE_RECOVERY,
    USE_RECOVERY,
    ADMIN_RESET
}
