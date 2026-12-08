package online.longlian.app.pojo.bo.auth;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MfaStatusResultBO {
    private boolean enabled;
    private LocalDateTime enabledAt;
    private List<String> methods;
    private int remainingRecoveryCodes;
}
