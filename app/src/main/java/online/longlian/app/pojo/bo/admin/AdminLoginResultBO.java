package online.longlian.app.pojo.bo.admin;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminLoginResultBO {
    private Long adminId;
    private String username;
    private String role;
    private String token;
    @Builder.Default
    private Boolean mfaRequired = Boolean.FALSE;
    private String mfaChallengeToken;
    private List<String> mfaMethods;
    private Integer remainingRecoveryCodes;
}
