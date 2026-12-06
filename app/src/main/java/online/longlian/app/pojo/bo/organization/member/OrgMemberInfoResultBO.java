package online.longlian.app.pojo.bo.organization.member;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgRoleBriefBO;
import online.longlian.common.enumeration.Status;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrgMemberInfoResultBO {
    private Long id;
    private Long userId;
    private String nickname;
    private String staffName;
    private String username;
    private String avatarUrl;
    private LocalDateTime joinedAt;
    private LocalDateTime lastSubmittedAt;
    private Integer submitCount;
    private Integer claimedTaskCount;
    private String orgRole;
    private List<OrgRoleBriefBO> roles;
    private Status status;
}
