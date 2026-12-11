package online.longlian.app.common.security;

import online.longlian.app.common.constants.InviteConstants;
import online.longlian.app.common.enumeration.AccessMode;
import online.longlian.app.common.enumeration.OrgPermission;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 本次请求声明的组织成员关系与请求级权限快照。只存在于 request attribute，不进入登录缓存。
 */
public final class OrganizationScope {

    private final long orgId;
    private final long memberId;
    private final long userId;
    private final String orgRole;
    private final AccessMode accessMode;
    private Set<OrgPermission> cachedPermissions;

    public OrganizationScope(long orgId, long memberId, long userId, String orgRole, AccessMode accessMode) {
        this.orgId = orgId;
        this.memberId = memberId;
        this.userId = userId;
        this.orgRole = orgRole;
        this.accessMode = accessMode;
    }

    public OrganizationScope(long orgId, long memberId, String orgRole) {
        this(orgId, memberId, 0L, orgRole, AccessMode.USER_SESSION);
    }

    public long orgId() {
        return orgId;
    }

    public long memberId() {
        return memberId;
    }

    public long userId() {
        return userId;
    }

    public String orgRole() {
        return orgRole;
    }

    public AccessMode accessMode() {
        return accessMode;
    }

    public boolean isOwner() {
        return InviteConstants.ROLE_ORG_OWNER.equals(orgRole);
    }

    public Set<OrgPermission> resolvePermissions(Supplier<Set<OrgPermission>> loader) {
        if (cachedPermissions != null) {
            return cachedPermissions;
        }
        if (isOwner()) {
            cachedPermissions = EnumSet.allOf(OrgPermission.class);
            return cachedPermissions;
        }
        Set<OrgPermission> loaded = loader.get();
        cachedPermissions = loaded == null || loaded.isEmpty()
                ? Set.of()
                : Set.copyOf(loaded);
        return cachedPermissions;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof OrganizationScope that)) {
            return false;
        }
        return orgId == that.orgId
                && memberId == that.memberId
                && Objects.equals(orgRole, that.orgRole);
    }

    @Override
    public int hashCode() {
        return Objects.hash(orgId, memberId, orgRole);
    }
}
