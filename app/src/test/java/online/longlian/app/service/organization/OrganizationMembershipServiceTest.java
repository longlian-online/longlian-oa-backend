package online.longlian.app.service.organization;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.OrganizationMapper;
import online.longlian.app.mapper.OrganizationMemberMapper;
import online.longlian.app.mapper.ProjectWorkshopMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.common.OrganizationMemberDetailsResultBO;
import online.longlian.app.pojo.bo.organization.MyOrgProfileResultBO;
import online.longlian.app.pojo.bo.organization.UpdateMyOrgProfileParamsBO;
import online.longlian.app.pojo.entity.Organization;
import online.longlian.app.pojo.entity.OrganizationMember;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.pojo.bo.common.DefaultOrganizationResultBO;
import online.longlian.common.enumeration.Status;
import online.longlian.app.pojo.bo.common.OrganizationMemberProfileResultBO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import org.mockito.ArgumentCaptor;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrganizationMembershipServiceTest {

    @Mock
    private OrganizationMapper organizationMapper;
    @Mock
    private OrganizationMemberMapper organizationMemberMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private ProjectWorkshopMapper projectWorkshopMapper;

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-04T00:00:00Z"), ZoneOffset.UTC);

    private OrganizationMembershipService service;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), OrganizationMember.class);
        service = new OrganizationMembershipService(organizationMapper, organizationMemberMapper, userMapper, FIXED_CLOCK, projectWorkshopMapper);
    }

    @Test
    void shouldGetMyOrgProfile() {
        LocalDateTime joinedAt = LocalDateTime.of(2026, 1, 1, 10, 0);
        when(organizationMapper.selectById(10L)).thenReturn(enabledOrg(10L));
        OrganizationMember member = OrganizationMember.builder()
                .id(100L).orgId(10L).userId(1L).orgRole("ORG_USER")
                .staffName("星野").joinedAt(joinedAt).status(Status.ENABLED)
                .build();
        when(organizationMemberMapper.selectOne(any())).thenReturn(member);

        MyOrgProfileResultBO profile = service.getMyOrgProfile(1L, 10L);

        assertThat(profile.getMemberId()).isEqualTo(100L);
        assertThat(profile.getOrgId()).isEqualTo(10L);
        assertThat(profile.getOrgRole()).isEqualTo("ORG_USER");
        assertThat(profile.getStaffName()).isEqualTo("星野");
        assertThat(profile.getJoinedAt()).isEqualTo(joinedAt);
    }

    @Test
    void shouldTrimAndClearMyOrgProfileStaffName() {
        when(organizationMapper.selectById(10L)).thenReturn(enabledOrg(10L));
        OrganizationMember member = member(100L, 10L, Status.ENABLED, "ORG_USER");
        when(organizationMemberMapper.selectOne(any())).thenReturn(member);

        service.updateMyOrgProfile(UpdateMyOrgProfileParamsBO.builder()
                .userId(1L).orgId(10L).staffName("  小樱  ").build());
        verify(organizationMemberMapper).updateStaffName(100L, "小樱", LocalDateTime.now(FIXED_CLOCK));

        service.updateMyOrgProfile(UpdateMyOrgProfileParamsBO.builder()
                .userId(1L).orgId(10L).staffName("   ").build());
        verify(organizationMemberMapper).updateStaffName(100L, null, LocalDateTime.now(FIXED_CLOCK));
    }

    @Test
    void shouldRejectTooLongStaffName() {
        when(organizationMapper.selectById(10L)).thenReturn(enabledOrg(10L));
        when(organizationMemberMapper.selectOne(any())).thenReturn(member(100L, 10L, Status.ENABLED, "ORG_USER"));

        assertThatThrownBy(() -> service.updateMyOrgProfile(UpdateMyOrgProfileParamsBO.builder()
                .userId(1L).orgId(10L).staffName("名".repeat(51)).build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());
    }

    @Test
    void shouldBatchGetStaffNameMap() {
        assertThat(service.getStaffNameMap(10L, List.of())).isEmpty();
        verifyNoInteractions(organizationMemberMapper);

        when(organizationMemberMapper.selectStaffNamesByOrgIdAndUserIds(10L, List.of(1L, 2L)))
                .thenReturn(List.of(
                        OrganizationMember.builder().userId(1L).staffName("署名A").build(),
                        OrganizationMember.builder().userId(2L).staffName(null).build()));

        Map<Long, String> map = service.getStaffNameMap(10L, List.of(1L, 2L));
        assertThat(map).containsExactlyEntriesOf(Map.of(1L, "署名A"));

        when(organizationMemberMapper.selectStaffNamesByOrgIdAndUserIds(10L, List.of(3L)))
                .thenReturn(List.of());
        assertThat(service.getStaffNameMap(10L, List.of(3L))).isEmpty();
    }

    /** 空 ID 列表不触发成员和用户查询。 */
    @Test
    void shouldSkipEmptyMemberProfileLookup() {
        assertThat(service.listMemberProfiles(1L, List.of())).isEmpty();
        verifyNoInteractions(organizationMemberMapper, userMapper);
    }

    /** 档案按组织和关联 ID 筛选，批量查用户，忽略已删除用户并回退空白昵称。 */
    @Test
    void shouldBatchLoadScopedMemberProfiles() {
        when(organizationMemberMapper.selectList(any())).thenReturn(List.of(
                OrganizationMember.builder().orgId(1L).userId(3L).build(),
                OrganizationMember.builder().orgId(1L).userId(2L).build(),
                OrganizationMember.builder().orgId(1L).userId(4L).build()));
        when(userMapper.selectBatchIds(List.of(3L, 2L, 4L))).thenReturn(List.of(
                User.builder().id(3L).nickname("  昵称  ").username("third").avatarFileId(30L).build(),
                User.builder().id(2L).nickname("  ").username("second").build()));

        var profiles = service.listMemberProfiles(1L, List.of(2L, 3L, 4L));
        assertThat(profiles).extracting(online.longlian.app.pojo.bo.common.OrganizationMemberDetailsResultBO::userId)
                .containsExactly(2L, 3L);
        assertThat(profiles).extracting(online.longlian.app.pojo.bo.common.OrganizationMemberDetailsResultBO::nickname)
                .containsExactly("second", "昵称");
        assertThat(profiles.get(1).avatarFileId()).isEqualTo(30L);
        ArgumentCaptor<LambdaQueryWrapper<OrganizationMember>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(organizationMemberMapper).selectList(captor.capture());
        assertThat(captor.getValue().getSqlSegment()).contains("org_id", "user_id");
        assertThat(captor.getValue().getParamNameValuePairs().values()).contains(1L, 2L, 3L, 4L);
    }

    /** 没有匹配组织成员时不查询用户。 */
    @Test
    void shouldSkipUsersWhenNoOrganizationMembersMatch() {
        when(organizationMemberMapper.selectList(any())).thenReturn(List.of());
        assertThat(service.listMemberProfiles(1L, List.of(2L))).isEmpty();
        verifyNoInteractions(userMapper);
    }

    @Test
    void shouldFilterEnabledMemberUserIdsByOrgAndUserStatus() {
        when(organizationMemberMapper.findEnabledUserIdsInOrg(1L, List.of())).thenReturn(java.util.Set.of());
        assertThat(service.filterEnabledMemberUserIds(1L, List.of())).isEmpty();
        verifyNoInteractions(userMapper);

        when(organizationMemberMapper.findEnabledUserIdsInOrg(1L, List.of(2L, 3L)))
                .thenReturn(java.util.Set.of(2L, 3L));
        when(userMapper.selectBatchIds(java.util.Set.of(2L, 3L))).thenReturn(List.of(
                User.builder().id(2L).status(Status.ENABLED).build(),
                User.builder().id(3L).status(Status.DISABLED).build()));
        assertThat(service.filterEnabledMemberUserIds(1L, List.of(2L, 3L))).containsExactly(2L);
    }

    @Test
    void shouldRequireEnabledMember() {
        when(organizationMapper.selectById(10L)).thenReturn(enabledOrg(10L));
        OrganizationMember member = member(100L, 10L, Status.ENABLED, "ORG_USER");
        when(organizationMemberMapper.selectOne(any())).thenReturn(member);

        assertThat(service.requireEnabledMember(1L, 10L)).isSameAs(member);
    }

    @Test
    void shouldRejectRequireEnabledMemberForEachUnavailableCase() {
        assertThatThrownBy(() -> service.requireEnabledMember(1L, null))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("组织不能为空");
        assertThatThrownBy(() -> service.requireEnabledMember(1L, 0L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("组织ID不合法");
        assertThatThrownBy(() -> service.requireEnabledMember(1L, -1L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("组织ID不合法");

        when(organizationMapper.selectById(10L)).thenReturn(null);
        assertThatThrownBy(() -> service.requireEnabledMember(1L, 10L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("组织不存在");

        when(organizationMapper.selectById(10L)).thenReturn(Organization.builder().id(10L).status(Status.DISABLED).build());
        assertThatThrownBy(() -> service.requireEnabledMember(1L, 10L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("组织已被禁用");

        when(organizationMapper.selectById(10L)).thenReturn(enabledOrg(10L));
        when(organizationMemberMapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> service.requireEnabledMember(1L, 10L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("您不是该组织成员");

        when(organizationMemberMapper.selectOne(any())).thenReturn(member(100L, 10L, Status.DISABLED, "ORG_USER"));
        assertThatThrownBy(() -> service.requireEnabledMember(1L, 10L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("您在该组织中的成员状态已被禁用");
    }

    @Test
    void shouldReturnEnabledDefaultOrganization() {
        when(userMapper.selectById(1L)).thenReturn(User.builder().id(1L).defaultOrgId(10L).build());
        when(organizationMapper.selectById(10L)).thenReturn(enabledOrg(10L));
        OrganizationMember member = member(100L, 10L, Status.ENABLED, "ORG_ADMIN");
        when(organizationMemberMapper.selectOne(any())).thenReturn(member);

        DefaultOrganizationResultBO result = service.findDefault(1L);

        assertThat(result.orgId()).isEqualTo(10L);
        assertThat(result.orgRole()).isEqualTo("ORG_ADMIN");
        verify(organizationMemberMapper, never()).selectList(any());
    }

    @Test
    void shouldKeepStoredDefaultOrgWhenItIsDisabled() {
        when(userMapper.selectById(1L)).thenReturn(User.builder().id(1L).defaultOrgId(10L).build());
        when(organizationMapper.selectById(10L)).thenReturn(Organization.builder().id(10L).status(Status.DISABLED).build());

        DefaultOrganizationResultBO result = service.findDefault(1L);

        assertThat(result.orgId()).isEqualTo(10L);
        assertThat(result.orgRole()).isNull();
        verify(organizationMemberMapper, never()).selectList(any());
        verify(organizationMemberMapper, never()).selectOne(any());
    }

    @Test
    void shouldReturnNoDefaultOrgWhenStoredIdIsZero() {
        when(userMapper.selectById(1L)).thenReturn(User.builder().id(1L).defaultOrgId(0L).build());

        DefaultOrganizationResultBO result = service.findDefault(1L);

        assertThat(result.orgId()).isNull();
        assertThat(result.orgRole()).isNull();
        verifyNoInteractions(organizationMapper, organizationMemberMapper);
    }

    @Test
    void shouldReturnNoDefaultOrgWhenUserDoesNotExist() {
        when(userMapper.selectById(1L)).thenReturn(null);

        assertThat(service.findDefault(1L)).isEqualTo(new DefaultOrganizationResultBO(null, null));
        verifyNoInteractions(organizationMapper, organizationMemberMapper);
    }


    @Test
    void shouldNotDependOnRedis() {
        assertThat(OrganizationMembershipService.class.getDeclaredFields())
                .extracting(Field::getType)
                .extracting(Class::getName)
                .noneMatch(name -> name.contains("Redis"));
    }

    @Test
    void shouldRejectUnassignableMember() {
        assertThatThrownBy(() -> service.requireAssignableMember(null, 10L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("组员不能为空");
        when(organizationMapper.selectById(10L)).thenReturn(enabledOrg(10L));
        when(organizationMemberMapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> service.requireAssignableMember(2L, 10L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("所选组员不是当前组织成员");
        when(organizationMemberMapper.selectOne(any())).thenReturn(member(100L, 10L, Status.DISABLED, "ORG_USER"));
        assertThatThrownBy(() -> service.requireAssignableMember(2L, 10L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("所选组员已被禁用");
    }

    @Test
    void shouldRejectAssignableMemberWhenOrganizationIsMissingOrDisabled() {
        when(organizationMapper.selectById(10L)).thenReturn(null,
                Organization.builder().id(10L).status(Status.DISABLED).build());

        assertThatThrownBy(() -> service.requireAssignableMember(2L, 10L))
                .isInstanceOf(AppException.class).hasMessage("组织不可用");
        assertThatThrownBy(() -> service.requireAssignableMember(2L, 10L))
                .isInstanceOf(AppException.class).hasMessage("组织不可用");
        verifyNoInteractions(organizationMemberMapper, userMapper);
    }

    @Test
    void shouldRejectNonPositiveAssignableUserIdsWithoutQueryingOrganization() {
        assertThatThrownBy(() -> service.requireAssignableMember(0L, 10L))
                .isInstanceOf(AppException.class).hasMessage("组员不能为空");
        assertThatThrownBy(() -> service.requireAssignableMember(-1L, 10L))
                .isInstanceOf(AppException.class).hasMessage("组员不能为空");
        verifyNoInteractions(organizationMapper, organizationMemberMapper, userMapper);
    }

    @Test
    void shouldReturnEnabledAssignableMember() {
        when(organizationMapper.selectById(10L)).thenReturn(enabledOrg(10L));
        OrganizationMember member = member(100L, 10L, Status.ENABLED, "ORG_USER");
        when(organizationMemberMapper.selectOne(any())).thenReturn(member);

        assertThat(service.requireAssignableMember(1L, 10L)).isSameAs(member);
    }

    @Test
    void shouldReturnEmptyMembersWithoutLoadingUsers() {
        when(organizationMemberMapper.selectList(any())).thenReturn(List.of());

        assertThat(service.listEnabledMembers(10L)).isEmpty();
        verifyNoInteractions(userMapper, organizationMapper);
    }

    @Test
    void shouldListEnabledMembersByDisplayNameAndSkipMissingUsers() {
        when(organizationMemberMapper.selectList(any())).thenReturn(List.of(
                OrganizationMember.builder().id(1L).orgId(10L).userId(2L).status(Status.ENABLED).build(),
                OrganizationMember.builder().id(2L).orgId(10L).userId(9L).status(Status.ENABLED).build(),
                OrganizationMember.builder().id(3L).orgId(10L).userId(1L).status(Status.ENABLED).build()));
        when(userMapper.selectBatchIds(any())).thenReturn(List.of(
                User.builder().id(2L).username("ming").nickname(" 小明 ").build(),
                User.builder().id(1L).username("owner").nickname("").build()));

        assertThat(service.listEnabledMembers(10L)).containsExactly(
                new OrganizationMemberProfileResultBO(1L, "owner"),
                new OrganizationMemberProfileResultBO(2L, "小明"));
        verifyNoInteractions(projectWorkshopMapper);
    }

    @Test
    void shouldPrioritizeJoinedProjectMembersWhenProjectIdProvided() {
        when(organizationMemberMapper.selectList(any())).thenReturn(List.of(
                OrganizationMember.builder().id(1L).orgId(10L).userId(1L).status(Status.ENABLED).build(),
                OrganizationMember.builder().id(2L).orgId(10L).userId(2L).status(Status.ENABLED).build(),
                OrganizationMember.builder().id(3L).orgId(10L).userId(3L).status(Status.ENABLED).build()));
        when(userMapper.selectBatchIds(any())).thenReturn(List.of(
                User.builder().id(1L).username("alpha").nickname("Alpha").build(),
                User.builder().id(2L).username("zoe").nickname("Zoe").build(),
                User.builder().id(3L).username("beta").nickname("Beta").build()));
        when(projectWorkshopMapper.selectJoinedUserIdsInOrgProject(10L, 50L)).thenReturn(List.of(2L));

        assertThat(service.listEnabledMembers(10L, 50L)).containsExactly(
                new OrganizationMemberProfileResultBO(2L, "Zoe", true),
                new OrganizationMemberProfileResultBO(1L, "Alpha", false),
                new OrganizationMemberProfileResultBO(3L, "Beta", false));
    }

    @Test
    void shouldListEnabledOwnerAndAdministratorsByUserId() {
        when(organizationMemberMapper.selectList(any())).thenReturn(List.of(
                OrganizationMember.builder().userId(8L).build(),
                OrganizationMember.builder().userId(2L).build(),
                OrganizationMember.builder().userId(8L).build(),
                OrganizationMember.builder().userId(null).build()));

        assertThat(service.listEnabledAdministratorIds(10L)).containsExactly(2L, 8L);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaQueryWrapper<OrganizationMember>> query =
                ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(organizationMemberMapper).selectList(query.capture());
        assertThat(query.getValue().getSqlSegment()).contains("org_role");
        assertThat(query.getValue().getSqlSegment()).contains("status");
    }

    /** 缺失身份或非法组织不能触发管理员查询。 */
    @Test
    void shouldReturnFalseForAdministratorCheckWithoutValidIdentity() {
        assertThat(service.isEnabledAdministrator(null, 10L)).isFalse();
        assertThat(service.isEnabledAdministrator(1L, null)).isFalse();
        assertThat(service.isEnabledAdministrator(1L, 0L)).isFalse();
        assertThat(service.isEnabledAdministrator(1L, -1L)).isFalse();
        verifyNoInteractions(organizationMapper, organizationMemberMapper, userMapper);
    }

    /** 组织不存在或停用时，即使有成员记录也不能获得管理员权限。 */
    @Test
    void shouldReturnFalseForAdministratorOfUnavailableOrganization() {
        when(organizationMapper.selectById(10L)).thenReturn(null,
                Organization.builder().id(10L).status(Status.DISABLED).build());
        assertThat(service.isEnabledAdministrator(1L, 10L)).isFalse();
        assertThat(service.isEnabledAdministrator(1L, 10L)).isFalse();
        verifyNoInteractions(organizationMemberMapper, userMapper);
    }

    /** 管理员查询必须同时约束用户、当前组织、启用状态和 owner/admin 角色。 */
    @Test
    void shouldScopeEnabledAdministratorCheckToCurrentUserOrganizationStatusAndRoles() {
        when(organizationMapper.selectById(10L)).thenReturn(enabledOrg(10L));
        when(organizationMemberMapper.selectCount(any())).thenReturn(1L);
        assertThat(service.isEnabledAdministrator(7L, 10L)).isTrue();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaQueryWrapper<OrganizationMember>> query =
                ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(organizationMemberMapper).selectCount(query.capture());
        LambdaQueryWrapper<OrganizationMember> wrapper = query.getValue();
        assertThat(wrapper.getSqlSegment()).contains("user_id", "org_id", "status", "org_role");
        assertThat(wrapper.getParamNameValuePairs().values()).containsExactlyInAnyOrder(
                7L, 10L, Status.ENABLED, "ORG_OWNER", "ORG_ADMIN");
        verifyNoInteractions(userMapper);
    }

    /** 普通成员、停用成员或跨组织管理员均不能匹配当前组织的管理员查询。 */
    @Test
    void shouldReturnFalseWhenNoEnabledAdministratorMatches() {
        when(organizationMapper.selectById(10L)).thenReturn(enabledOrg(10L));
        when(organizationMemberMapper.selectCount(any())).thenReturn(0L);
        assertThat(service.isEnabledAdministrator(7L, 10L)).isFalse();
    }

    private Organization enabledOrg(long orgId) {
        return Organization.builder().id(orgId).status(Status.ENABLED).build();
    }

    private OrganizationMember member(long id, long orgId, Status status, String role) {
        return OrganizationMember.builder().id(id).orgId(orgId).userId(1L).orgRole(role).status(status).build();
    }
}
