package online.longlian.app.service.rbac;

import online.longlian.app.common.enumeration.OrgPermission;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.mapper.OrgMemberRoleMapper;
import online.longlian.app.mapper.OrgRoleMapper;
import online.longlian.app.mapper.OrgRolePermissionMapper;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgRoleResultBO;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgRoleSaveBO;
import online.longlian.app.pojo.entity.OrgRole;
import online.longlian.app.pojo.entity.OrgRolePermission;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrgRoleServiceTest {

    @Mock
    private OrgRoleMapper orgRoleMapper;
    @Mock
    private OrgRolePermissionMapper orgRolePermissionMapper;
    @Mock
    private OrgMemberRoleMapper orgMemberRoleMapper;

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-06T00:00:00Z"), ZoneOffset.UTC);
    private OrgRoleService service;

    @BeforeEach
    void setUp() {
        service = new OrgRoleService(orgRoleMapper, orgRolePermissionMapper, orgMemberRoleMapper, clock);
    }

    @Test
    void shouldCreateRoleAndRejectDuplicateNameOrInvalidPermissionCode() {
        when(orgRoleMapper.findByOrgIdAndName(10L, "招新组长")).thenReturn(OrgRole.builder().id(1L).build());
        assertThatThrownBy(() -> service.createRole(new OrgRoleSaveBO(10L, null, "招新组长", null, List.of())))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("角色名称已存在");

        when(orgRoleMapper.findByOrgIdAndName(10L, "文件组长")).thenReturn(null);
        assertThatThrownBy(() -> service.createRole(new OrgRoleSaveBO(10L, null, "文件组长", null, List.of("org:files", "org:unknown"))))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("存在无效的权限编码");

        doAnswer(invocation -> {
            OrgRole role = invocation.getArgument(0);
            role.setId(55L);
            return 1;
        }).when(orgRoleMapper).insert(any(OrgRole.class));

        OrgRoleResultBO created = service.createRole(new OrgRoleSaveBO(10L, null, "文件组长", "负责文件", List.of("org:files")));
        assertThat(created.id()).isEqualTo(55L);
        assertThat(created.permissions()).hasSize(1);
        assertThat(created.permissions().get(0).code()).isEqualTo("org:files");
        verify(orgRolePermissionMapper).insert(any(OrgRolePermission.class));
    }

    @Test
    void shouldDeleteRoleAndCleanBindings() {
        when(orgRoleMapper.findByOrgIdAndId(10L, 55L)).thenReturn(OrgRole.builder().id(55L).orgId(10L).build());

        service.deleteRole(10L, 55L);

        verify(orgMemberRoleMapper).deleteByRoleId(55L);
        verify(orgRolePermissionMapper).deleteByRoleId(55L);
        verify(orgRoleMapper).deleteById(55L);
    }

    @Test
    void shouldInitializeDefaultAdminRoleIdempotently() {
        when(orgRoleMapper.findByOrgIdAndName(10L, OrgRoleService.DEFAULT_ADMIN_ROLE_NAME)).thenReturn(null);
        doAnswer(invocation -> {
            OrgRole role = invocation.getArgument(0);
            role.setId(77L);
            return 1;
        }).when(orgRoleMapper).insert(any(OrgRole.class));

        OrgRole role = service.initializeDefaultAdminRole(10L);

        assertThat(role.getId()).isEqualTo(77L);
        verify(orgRolePermissionMapper, times(OrgPermission.values().length)).insert(any(OrgRolePermission.class));

        when(orgRoleMapper.findByOrgIdAndName(10L, OrgRoleService.DEFAULT_ADMIN_ROLE_NAME)).thenReturn(role);
        assertThat(service.initializeDefaultAdminRole(10L)).isSameAs(role);
    }

    @Test
    void shouldListUpdateAndValidateRoleInputs() {
        assertThat(service.listAssignablePermissions()).hasSize(OrgPermission.values().length);

        when(orgRoleMapper.listByOrgId(10L)).thenReturn(List.of());
        assertThat(service.listRoles(10L)).isEmpty();

        OrgRole role = OrgRole.builder().id(55L).orgId(10L).name("文件管").description("说明").build();
        when(orgRoleMapper.listByOrgId(10L)).thenReturn(List.of(role));
        when(orgRolePermissionMapper.listByRoleIds(List.of(55L))).thenReturn(List.of(
                OrgRolePermission.builder().orgId(10L).roleId(55L).permissionCode("org:files").build()));
        when(orgMemberRoleMapper.countActiveMembersByRoleIds(10L, List.of(55L)))
                .thenReturn(List.of(new OrgMemberRoleMapper.RoleMemberCount(55L, 3L)));

        List<OrgRoleResultBO> listed = service.listRoles(10L);
        assertThat(listed).hasSize(1);
        assertThat(listed.get(0).memberCount()).isEqualTo(3L);
        assertThat(listed.get(0).permissions()).hasSize(1);

        when(orgRoleMapper.findByOrgIdAndId(10L, 55L)).thenReturn(role);
        when(orgRoleMapper.findByOrgIdAndName(10L, "重复名")).thenReturn(OrgRole.builder().id(99L).build());
        assertThatThrownBy(() -> service.updateRole(new OrgRoleSaveBO(10L, 55L, "重复名", null, List.of())))
                .isInstanceOf(AppException.class).hasMessageContaining("角色名称已存在");

        assertThatThrownBy(() -> service.createRole(new OrgRoleSaveBO(10L, null, "  ", null, List.of())))
                .isInstanceOf(AppException.class).hasMessageContaining("角色名称不能为空");
        assertThatThrownBy(() -> service.createRole(new OrgRoleSaveBO(10L, null, "a".repeat(33), null, List.of())))
                .isInstanceOf(AppException.class).hasMessageContaining("长度不能超过32");
        assertThatThrownBy(() -> service.createRole(new OrgRoleSaveBO(10L, null, "正常名", "d".repeat(201), List.of())))
                .isInstanceOf(AppException.class).hasMessageContaining("长度不能超过200");
        assertThatThrownBy(() -> service.createRole(new OrgRoleSaveBO(10L, null, "正常名", null, Collections.singletonList(null))))
                .isInstanceOf(AppException.class).hasMessageContaining("存在无效的权限编码");
    }
}
