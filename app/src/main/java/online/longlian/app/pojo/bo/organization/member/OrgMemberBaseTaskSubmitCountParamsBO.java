package online.longlian.app.pojo.bo.organization.member;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrgMemberBaseTaskSubmitCountParamsBO {
    private Long memberId;
    private Long orgId;
}
