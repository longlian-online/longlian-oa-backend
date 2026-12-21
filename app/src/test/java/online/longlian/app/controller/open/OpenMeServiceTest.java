package online.longlian.app.controller.open;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.mapper.OpenApiKeyMapper;
import online.longlian.app.mapper.OrganizationMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.entity.OpenApiKey;
import online.longlian.app.pojo.entity.Organization;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.pojo.vo.open.OpenMeVO;
import online.longlian.app.service.project.PlanningAccessPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OpenMeServiceTest {

    @Mock
    private UserMapper userMapper;
    @Mock
    private OrganizationMapper organizationMapper;
    @Mock
    private OpenApiKeyMapper openApiKeyMapper;
    @Mock
    private PlanningAccessPolicy planningAccessPolicy;

    private OpenMeService openMeService;

    @BeforeEach
    void setUp() {
        openMeService = new OpenMeService(userMapper, organizationMapper, openApiKeyMapper, planningAccessPolicy);
    }

    @Test
    void shouldReturnPrincipalIdentityWithPlanningOverrideFlag() {
        User user = new User();
        user.setId(10L);
        user.setUsername("alice");
        user.setNickname("爱丽丝");
        Organization org = new Organization();
        org.setId(20L);
        org.setName("白箱汉化组");
        OpenApiKey key = OpenApiKey.builder().id(30L).name("自动化脚本").build();

        when(userMapper.selectById(10L)).thenReturn(user);
        when(organizationMapper.selectById(20L)).thenReturn(org);
        when(openApiKeyMapper.selectById(30L)).thenReturn(key);
        when(planningAccessPolicy.hasPlanningOverride(20L, 10L)).thenReturn(true);

        OpenMeVO vo = openMeService.getMe(new OpenApiPrincipal(30L, 10L, 20L));

        assertThat(vo.getUserId()).isEqualTo(10L);
        assertThat(vo.getUsername()).isEqualTo("alice");
        assertThat(vo.getNickname()).isEqualTo("爱丽丝");
        assertThat(vo.getOrgId()).isEqualTo(20L);
        assertThat(vo.getOrgName()).isEqualTo("白箱汉化组");
        assertThat(vo.getKeyId()).isEqualTo(30L);
        assertThat(vo.getKeyName()).isEqualTo("自动化脚本");
        assertThat(vo.isHasPlanningOverride()).isTrue();

        when(planningAccessPolicy.hasPlanningOverride(20L, 10L)).thenReturn(false);
        assertThat(openMeService.getMe(new OpenApiPrincipal(30L, 10L, 20L)).isHasPlanningOverride()).isFalse();
    }

    @Test
    void shouldThrowUnauthorizedWhenAnyEntityMissing() {
        when(userMapper.selectById(10L)).thenReturn(null);

        assertThatThrownBy(() -> openMeService.getMe(new OpenApiPrincipal(30L, 10L, 20L)))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.UNAUTHORIZED.getCode());
    }
}
