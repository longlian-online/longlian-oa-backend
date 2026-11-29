package online.longlian.app.pojo.bo.organization.member;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrgAdminGenerateJoinOrgInviteCodeParamsBO {
    private Long creatorId;
    private Long orgId;
    private LocalDateTime expiredAt;
    private Integer maxUses;
}
