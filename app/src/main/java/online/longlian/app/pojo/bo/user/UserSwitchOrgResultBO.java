package online.longlian.app.pojo.bo.user;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserSwitchOrgResultBO {
    private Long id;
    private String name;
    private String avatarUrl;
    private String role;
    private Boolean siteNavigationEnabled;
}
