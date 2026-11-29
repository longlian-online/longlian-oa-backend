package online.longlian.app.pojo.bo.organization.member;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrgMemberBaseTaskSubmitCountItemBO {
    private Long baseTaskId;
    private String baseTaskName;
    private Integer submitCount;
}
