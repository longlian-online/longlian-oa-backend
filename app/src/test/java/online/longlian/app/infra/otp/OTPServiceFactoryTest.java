package online.longlian.app.infra.otp;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.common.enumeration.OTPType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OTPServiceFactoryTest {

    @Test
    void shouldThrowForUnsupportedOtpType() {
        OTPServiceFactory factory = new OTPServiceFactory(List.of());
        assertThatThrownBy(() -> factory.get(OTPType.EmailVerify))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.OPERATION_FAIL.getCode());
    }
}
