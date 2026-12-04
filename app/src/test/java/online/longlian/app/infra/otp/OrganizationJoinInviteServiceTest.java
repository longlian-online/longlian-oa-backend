package online.longlian.app.infra.otp;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.OrganizationJoinOtpMapper;
import online.longlian.app.mapper.OrganizationMapper;
import online.longlian.app.pojo.bo.common.OTPGenerateContextBO;
import online.longlian.app.pojo.entity.Organization;
import online.longlian.common.enumeration.Status;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrganizationJoinInviteServiceTest {

    @Mock
    private OneTimePasswordService oneTimePasswordService;
    @Mock
    private OrganizationJoinOtpMapper organizationJoinOtpMapper;
    @Mock
    private OrganizationMapper organizationMapper;

    @Test
    void shouldRejectMissingOrDisabledOrganization() {
        OrganizationJoinInviteService service = new OrganizationJoinInviteService(
                oneTimePasswordService, organizationJoinOtpMapper, organizationMapper);

        when(organizationMapper.selectById(99L)).thenReturn(null);
        assertThatThrownBy(() -> service.generate(OTPGenerateContextBO.builder().orgId(99L).build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());

        when(organizationMapper.selectById(100L))
                .thenReturn(Organization.builder().id(100L).status(Status.DISABLED).build());
        assertThatThrownBy(() -> service.generate(OTPGenerateContextBO.builder().orgId(100L).build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());
    }
}
