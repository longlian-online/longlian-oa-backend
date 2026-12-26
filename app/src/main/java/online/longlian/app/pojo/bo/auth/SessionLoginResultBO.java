package online.longlian.app.pojo.bo.auth;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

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
    @Builder.Default
    private Boolean mfaRequired = Boolean.FALSE;
    private String mfaChallengeToken;
    private List<String> mfaMethods;
    private Integer remainingRecoveryCodes;
}
