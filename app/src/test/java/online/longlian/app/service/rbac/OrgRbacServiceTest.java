package online.longlian.app.service.rbac;

import online.longlian.app.common.constants.InviteConstants;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.mapper.OrgMemberRoleMapper;
import online.longlian.app.mapper.OrgPermissionMapper;
import online.longlian.app.mapper.OrgRoleMapper;
import online.longlian.app.mapper.OrgRolePermissionMapper;
import online.longlian.app.mapper.OrganizationMapper;
import online.longlian.app.mapper.OrganizationMemberMapper;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgRoleBriefBO;
import online.longlian.app.pojo.entity.OrgRole;
import online.longlian.app.pojo.entity.Organization;
import online.longlian.app.pojo.entity.OrganizationMember;
import online.longlian.common.enumeration.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrgRbacServiceTest {

    @Mock
    private OrgPermissionMapper orgPermissionMapper;
    @Mock
    private OrgRoleMapper orgRoleMapper;
    @Mock
    private OrgMemberRoleMapper orgMemberRoleMapper;
    @Mock
    private OrganizationMapper organizationMapper;
    @Mock
    private OrganizationMemberMapper organizationMemberMapper;

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-06T00:00:00Z"), ZoneOffset.UTC);
    private OrgRbacService service;

    @BeforeEach
    void setUp() {
        service = new OrgRbacService(
                orgPermissionMapper, orgRoleMapper, orgMemberRoleMapper, organizationMapper, organizationMemberMapper, clock);
    }

    @Test
    void shouldResolveOwnerPermissionsFromEnabledCatalog() {
        OrganizationMember owner = OrganizationMember.builder().id(1L).orgId(10L).userId(100L).orgRole(InviteConstants.ROLE_ORG_OWNER).build();
        when(orgPermissionMapper.existsEnabledByCodes(List.of("org:projects"))).thenReturn(true);
        when(orgPermissionMapper.listEnabledCodes()).thenReturn(List.of("org:projects", "org:files"));

        assertThat(service.hasAnyPermission(10L, owner, List.of("org:projects"))).isTrue();
        assertThat(service.resolveEffectivePermissions(10L, owner)).containsExactly("org:projects", "org:files");
    }

    @Test
    void shouldResolveRegularMemberPermissionsFromRoleBindings() {
        OrganizationMember member = OrganizationMember.builder().id(2L).orgId(10L).userId(200L).orgRole(InviteConstants.ROLE_ORG_USER).build();
        when(orgMemberRoleMapper.countMatchingEnabledPermissionsForMember(10L, 2L, List.of("org:files"))).thenReturn(1L);
        when(orgMemberRoleMapper.selectEnabledPermissionCodesByMemberId(10L, 2L)).thenReturn(List.of("org:files"));

        assertThat(service.hasAnyPermission(10L, member, List.of("org:files"))).isTrue();
        assertThat(service.resolveEffectivePermissions(10L, member)).containsExactly("org:files");
    }

    @Test
    void shouldCheckEnabledOrgAndMemberInHasPermission() {
        when(organizationMapper.selectById(10L)).thenReturn(Organization.builder().id(10L).status(Status.ENABLED).build());
        OrganizationMember member = OrganizationMember.builder().id(2L).orgId(10L).userId(200L).orgRole(InviteConstants.ROLE_ORG_USER).status(Status.ENABLED).build();
        when(organizationMemberMapper.findEnabledByUserIdAndOrgId(200L, 10L)).thenReturn(member);
        when(orgMemberRoleMapper.countMatchingEnabledPermissionsForMember(10L, 2L, List.of(OrgRbacService.PERM_PLANNING_OVERRIDE))).thenReturn(1L);

        assertThat(service.hasPermission(10L, 200L, OrgRbacService.PERM_PLANNING_OVERRIDE)).isTrue();
    }

    @Test
    void shouldMergeOwnersAndPermissionHoldersForNotifications() {
        when(orgPermissionMapper.existsEnabledByCodes(List.of("org:applications"))).thenReturn(true);
        when(organizationMemberMapper.listEnabledOwnerUserIds(10L)).thenReturn(List.of(1L));
        when(orgMemberRoleMapper.selectEnabledMemberUserIdsByPermissionCode(10L, "org:applications")).thenReturn(List.of(1L, 3L, 5L));

        assertThat(service.listEnabledMemberUserIdsWithPermission(10L, "org:applications")).containsExactly(1L, 3L, 5L);
    }

    @Test
    void shouldAssignMultipleRolesAndRejectOwnerOrInvalidRole() {
        OrganizationMember owner = OrganizationMember.builder().id(1L).orgId(10L).orgRole(InviteConstants.ROLE_ORG_OWNER).build();
        when(organizationMemberMapper.selectById(1L)).thenReturn(owner);
        assertThatThrownBy(() -> service.assignMemberRoles(10L, 1L, List.of(100L)))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("不可修改组织所有者");

        OrganizationMember user = OrganizationMember.builder().id(2L).orgId(10L).orgRole(InviteConstants.ROLE_ORG_USER).build();
        when(organizationMemberMapper.selectById(2L)).thenReturn(user);
        OrgRole r1 = OrgRole.builder().id(100L).orgId(10L).name("招新管").build();
        OrgRole r2 = OrgRole.builder().id(101L).orgId(10L).name("文件管").build();
        when(orgRoleMapper.listByOrgIdAndIds(10L, List.of(100L, 101L))).thenReturn(List.of(r1, r2));

        List<OrgRoleBriefBO> assigned = service.assignMemberRoles(10L, 2L, List.of(100L, 101L));

        assertThat(assigned).extracting(OrgRoleBriefBO::name).containsExactly("招新管", "文件管");
        verify(orgMemberRoleMapper).deleteByMemberId(2L);
        verify(orgMemberRoleMapper, times(2)).insert(any(online.longlian.app.pojo.entity.OrgMemberRole.class));
    }

    @Test
    void shouldHandleGuardClausesAndMemberRoleLookup() {
        assertThat(service.hasAnyPermission(null, null, List.of())).isFalse();
        assertThat(service.hasPermission(null, 1L, "org:files")).isFalse();
        when(organizationMapper.selectById(10L)).thenReturn(Organization.builder().id(10L).status(Status.DISABLED).build());
        assertThat(service.hasPermission(10L, 1L, "org:files")).isFalse();

        when(organizationMapper.selectById(10L)).thenReturn(Organization.builder().id(10L).status(Status.ENABLED).build());
        when(organizationMemberMapper.findEnabledByUserIdAndOrgId(1L, 10L)).thenReturn(null);
        assertThat(service.hasPermission(10L, 1L, "org:files")).isFalse();

        assertThat(service.resolveEffectivePermissions(null, null)).isEmpty();
        assertThat(service.listEnabledMemberUserIdsWithPermission(null, "org:applications")).isEmpty();
        when(orgPermissionMapper.existsEnabledByCodes(List.of("org:disabled"))).thenReturn(false);
        assertThat(service.listEnabledMemberUserIdsWithPermission(10L, "org:disabled")).isEmpty();

        assertThat(service.hasAnyAssignedRole(null, 1L)).isFalse();
        when(orgMemberRoleMapper.countActiveRolesForMember(10L, 2L)).thenReturn(1L);
        assertThat(service.hasAnyAssignedRole(10L, 2L)).isTrue();

        assertThat(service.listMemberRolesMap(10L, List.of())).isEmpty();
        when(orgMemberRoleMapper.listByMemberIds(List.of(3L))).thenReturn(List.of(
                online.longlian.app.pojo.entity.OrgMemberRole.builder().orgId(99L).memberId(3L).roleId(100L).build()));
        assertThat(service.listMemberRolesMap(10L, List.of(3L))).isEmpty();
        when(orgMemberRoleMapper.listByMemberIds(List.of(2L))).thenReturn(List.of(
                online.longlian.app.pojo.entity.OrgMemberRole.builder().orgId(10L).memberId(2L).roleId(100L).build()));
        when(orgRoleMapper.listByOrgIdAndIds(10L, java.util.Set.of(100L)))
                .thenReturn(List.of(OrgRole.builder().id(100L).orgId(10L).name("招新管").build()));
        assertThat(service.listMemberRolesMap(10L, List.of(2L)).get(2L))
                .extracting(OrgRoleBriefBO::name).containsExactly("招新管");

        OrgPermissionMapper defaultPermMapper = org.mockito.Mockito.mock(
                OrgPermissionMapper.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        assertThat(defaultPermMapper.listEnabledByIds(List.of())).isEmpty();
        assertThat(defaultPermMapper.existsEnabledByCodes(List.of())).isFalse();
        OrgRolePermissionMapper defaultRolePermMapper = org.mockito.Mockito.mock(
                OrgRolePermissionMapper.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        assertThat(defaultRolePermMapper.listByRoleIds(List.of())).isEmpty();
        OrgMemberRoleMapper defaultMemberRoleMapper = org.mockito.Mockito.mock(
                OrgMemberRoleMapper.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        assertThat(defaultMemberRoleMapper.listByMemberIds(List.of())).isEmpty();

        when(organizationMemberMapper.selectById(99L)).thenReturn(null);
        assertThatThrownBy(() -> service.assignMemberRoles(10L, 99L, List.of()))
                .isInstanceOf(AppException.class).hasMessageContaining("成员不存在");
        OrganizationMember user = OrganizationMember.builder().id(2L).orgId(10L).orgRole(InviteConstants.ROLE_ORG_USER).build();
        when(organizationMemberMapper.selectById(2L)).thenReturn(user);
        assertThatThrownBy(() -> service.assignMemberRoles(10L, 2L, java.util.Collections.singletonList(null)))
                .isInstanceOf(AppException.class).hasMessageContaining("角色ID不能为空");
    }
}
