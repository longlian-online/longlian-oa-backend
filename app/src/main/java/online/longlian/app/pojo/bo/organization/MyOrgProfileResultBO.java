package online.longlian.app.pojo.bo.organization;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MyOrgProfileResultBO {
    private Long memberId;
    private Long orgId;
    private String orgRole;
    private String staffName;
    private LocalDateTime joinedAt;
}
