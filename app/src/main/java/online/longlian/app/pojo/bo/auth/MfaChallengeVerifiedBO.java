package online.longlian.app.pojo.bo.auth;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.enumeration.MfaSubjectType;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MfaChallengeVerifiedBO {
    private MfaSubjectType subjectType;
    private Long subjectId;
    private boolean usedRecoveryCode;
    private Integer remainingRecoveryCodes;
}
