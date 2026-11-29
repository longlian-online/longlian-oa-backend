package online.longlian.app.service.auth;

import lombok.Data;

@Data
class RefreshSessionRecord {
    private long userId;
    private long createdAt;
    private String currentHash;
    private String previousHash;
    private Long previousValidUntil;
    private String successorAccess;
    private String successorRefresh;
}
