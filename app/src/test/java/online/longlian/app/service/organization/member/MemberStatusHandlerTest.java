package online.longlian.app.service.organization.member;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.mapper.OrganizationMemberMapper;
import online.longlian.app.pojo.entity.OrganizationMember;
import online.longlian.common.enumeration.Status;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MemberStatusHandlerTest {

    @Mock
    private OrganizationMemberMapper organizationMemberMapper;

    private final Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneId.of("UTC"));
    private MemberStatusHandler handler;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), OrganizationMember.class);
        handler = new MemberStatusHandler(organizationMemberMapper, clock);
    }

    @Test
    void getAndValidateMember_notFound_throws() {
        when(organizationMemberMapper.selectById(99L)).thenReturn(null);

        assertThatThrownBy(() -> handler.getAndValidateMember(99L, 1L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("成员不存在");
    }

    @Test
    void getAndValidateMember_wrongOrg_throws() {
        OrganizationMember member = OrganizationMember.builder().id(1L).orgId(2L).build();
        when(organizationMemberMapper.selectById(1L)).thenReturn(member);

        assertThatThrownBy(() -> handler.getAndValidateMember(1L, 99L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("成员不存在");
    }

    @Test
    void getAndValidateMember_valid_returnsMember() {
        OrganizationMember member = OrganizationMember.builder().id(1L).orgId(10L).build();
        when(organizationMemberMapper.selectById(1L)).thenReturn(member);

        OrganizationMember result = handler.getAndValidateMember(1L, 10L);

        assertThat(result.getId()).isEqualTo(1L);
    }

    @Test
    void validateCanChangeStatus_nonOwnerDisablingRoleHolder_throws() {
        OrganizationMember operator = OrganizationMember.builder().id(10L).userId(100L).orgRole("ORG_USER").build();
        OrganizationMember target = OrganizationMember.builder().id(1L).userId(200L).orgRole("ORG_USER").build();

        assertThatThrownBy(() -> handler.validateCanChangeStatus(operator, target, Status.DISABLED, true))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("管理员不可被禁用");
    }

    @Test
    void validateCanChangeStatus_ownerDisablingOwner_throws() {
        OrganizationMember operator = OrganizationMember.builder().id(10L).userId(100L).orgRole("ORG_OWNER").build();
        OrganizationMember owner = OrganizationMember.builder().id(1L).userId(200L).orgRole("ORG_OWNER").build();

        assertThatThrownBy(() -> handler.validateCanChangeStatus(operator, owner, Status.DISABLED, false))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("管理员不可被禁用");
    }

    @Test
    void validateCanChangeStatus_selfDisable_throws() {
        OrganizationMember operator = OrganizationMember.builder().id(10L).userId(100L).orgRole("ORG_USER").build();
        OrganizationMember self = OrganizationMember.builder().id(10L).userId(100L).orgRole("ORG_USER").build();

        assertThatThrownBy(() -> handler.validateCanChangeStatus(operator, self, Status.DISABLED, false))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("不能禁用自己");
    }

    @Test
    void validateCanChangeStatus_ownerDisablingRoleHolder_throws() {
        OrganizationMember operator = OrganizationMember.builder().id(10L).userId(100L).orgRole("ORG_OWNER").build();
        OrganizationMember target = OrganizationMember.builder().id(1L).userId(200L).orgRole("ORG_USER").build();
        assertThatThrownBy(() -> handler.validateCanChangeStatus(operator, target, Status.DISABLED, true))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("管理员不可被禁用");
    }

    @Test
    void validateCanChangeStatus_adminEnable_noException() {
        OrganizationMember operator = OrganizationMember.builder().id(10L).userId(100L).orgRole("ORG_USER").build();
        OrganizationMember target = OrganizationMember.builder().id(1L).userId(200L).orgRole("ORG_ADMIN").build();
        assertThatCode(() -> handler.validateCanChangeStatus(operator, target, Status.ENABLED, true))
                .doesNotThrowAnyException();
    }

    @Test
    void validateCanChangeStatus_normalUserDisable_noException() {
        OrganizationMember operator = OrganizationMember.builder().id(10L).userId(100L).orgRole("ORG_USER").build();
        OrganizationMember user = OrganizationMember.builder().id(1L).userId(200L).orgRole("ORG_USER").build();
        assertThatCode(() -> handler.validateCanChangeStatus(operator, user, Status.DISABLED, false))
                .doesNotThrowAnyException();
    }

    @Test
    void updateMemberStatus_callsMapper() {
        OrganizationMember member = OrganizationMember.builder().id(1L).build();
        when(organizationMemberMapper.update(isNull(), any())).thenReturn(1);

        handler.updateMemberStatus(member, Status.DISABLED);

        verify(organizationMemberMapper).update(isNull(), any());
    }
}
