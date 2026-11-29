package online.longlian.app.pojo.bo.organization.member;

import online.longlian.app.common.enumeration.OrganizationRole;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrgMemberChangeRoleParamsBO {
    private Long orgId;
    private Long operatorUserId;
    private Long memberId;
    private OrganizationRole orgRole;
}
