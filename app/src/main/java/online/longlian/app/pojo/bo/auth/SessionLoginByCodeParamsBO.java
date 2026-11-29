package online.longlian.app.pojo.bo.auth;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SessionLoginByCodeParamsBO {
    private String email;
    private String code;
}
