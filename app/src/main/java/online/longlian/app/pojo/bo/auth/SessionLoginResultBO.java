package online.longlian.app.pojo.bo.auth;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SessionLoginResultBO {
    private Long userId;
    private Long defaultOrgId;
    private String token;
    private String refreshToken;
    private String role;
}
