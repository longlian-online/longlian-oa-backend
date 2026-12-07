package online.longlian.app.pojo.bo.user;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrgSimpleInfoBO {
    private Long id;
    private String name;
    private String avatarUrl;
    private String role;
    private List<String> permissions;
    private Boolean siteNavigationEnabled;
}
