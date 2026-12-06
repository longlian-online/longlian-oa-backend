package online.longlian.app.service.rbac;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.mapper.OrgMemberRoleMapper;
import online.longlian.app.mapper.OrgPermissionMapper;
import online.longlian.app.mapper.OrgRoleMapper;
import online.longlian.app.mapper.OrgRolePermissionMapper;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgRoleResultBO;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgRoleSaveBO;
import online.longlian.app.pojo.entity.OrgPermission;
import online.longlian.app.pojo.entity.OrgRole;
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
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrgRoleServiceTest {

    @Mock
    private OrgRoleMapper orgRoleMapper;
    @Mock
    private OrgPermissionMapper orgPermissionMapper;
    @Mock
    private OrgRolePermissionMapper orgRolePermissionMapper;
    @Mock
    private OrgMemberRoleMapper orgMemberRoleMapper;

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-06T00:00:00Z"), ZoneOffset.UTC);
    private OrgRoleService service;

    @BeforeEach
    void setUp() {
        service = new OrgRoleService(orgRoleMapper, orgPermissionMapper, orgRolePermissionMapper, orgMemberRoleMapper, clock);
    }

    @Test
    void shouldCreateRoleAndRejectDuplicateNameOrDisabledPermission() {
        when(orgRoleMapper.findByOrgIdAndName(10L, "招新组长")).thenReturn(OrgRole.builder().id(1L).build());
        assertThatThrownBy(() -> service.createRole(new OrgRoleSaveBO(10L, null, "招新组长", null, List.of())))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("角色名称已存在");

        when(orgRoleMapper.findByOrgIdAndName(10L, "文件组长")).thenReturn(null);
        when(orgPermissionMapper.listEnabledByIds(List.of(2L, 99L)))
                .thenReturn(List.of(OrgPermission.builder().id(2L).code("org:files").status(Status.ENABLED).build()));
        assertThatThrownBy(() -> service.createRole(new OrgRoleSaveBO(10L, null, "文件组长", null, List.of(2L, 99L))))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("无效或已停用的权限");

        OrgPermission filePerm = OrgPermission.builder().id(2L).code("org:files").name("文件管理").groupName("内容与配置").sortOrder(20).status(Status.ENABLED).build();
        when(orgPermissionMapper.listEnabledByIds(List.of(2L))).thenReturn(List.of(filePerm));
        doAnswer(invocation -> {
            OrgRole role = invocation.getArgument(0);
            role.setId(55L);
            return 1;
        }).when(orgRoleMapper).insert(any(OrgRole.class));

        OrgRoleResultBO created = service.createRole(new OrgRoleSaveBO(10L, null, "文件组长", "负责文件", List.of(2L)));
        assertThat(created.id()).isEqualTo(55L);
        assertThat(created.permissions()).hasSize(1);
        verify(orgRolePermissionMapper).insert(any(online.longlian.app.pojo.entity.OrgRolePermission.class));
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
        OrgPermission p1 = OrgPermission.builder().id(1L).code("org:projects").status(Status.ENABLED).build();
        when(orgRoleMapper.findByOrgIdAndName(10L, OrgRoleService.DEFAULT_ADMIN_ROLE_NAME)).thenReturn(null);
        when(orgPermissionMapper.listEnabledOrdered()).thenReturn(List.of(p1));
        doAnswer(invocation -> {
            OrgRole role = invocation.getArgument(0);
            role.setId(77L);
            return 1;
        }).when(orgRoleMapper).insert(any(OrgRole.class));

        OrgRole role = service.initializeDefaultAdminRole(10L);

        assertThat(role.getId()).isEqualTo(77L);
        verify(orgRolePermissionMapper).insert(any(online.longlian.app.pojo.entity.OrgRolePermission.class));

        when(orgRoleMapper.findByOrgIdAndName(10L, OrgRoleService.DEFAULT_ADMIN_ROLE_NAME)).thenReturn(role);
        assertThat(service.initializeDefaultAdminRole(10L)).isSameAs(role);
    }

    @Test
    void shouldListUpdateAndValidateRoleInputs() {
        when(orgRoleMapper.listByOrgId(10L)).thenReturn(List.of());
        assertThat(service.listRoles(10L)).isEmpty();

        OrgRole role = OrgRole.builder().id(55L).orgId(10L).name("文件管").description("说明").build();
        OrgPermission perm = OrgPermission.builder()
                .id(2L).code("org:files").name("文件管理").groupName("内容与配置").sortOrder(20).status(Status.ENABLED).build();
        when(orgRoleMapper.listByOrgId(10L)).thenReturn(List.of(role));
        when(orgRolePermissionMapper.listByRoleIds(List.of(55L))).thenReturn(List.of(
                online.longlian.app.pojo.entity.OrgRolePermission.builder().orgId(10L).roleId(55L).permissionId(2L).build()));
        when(orgPermissionMapper.selectBatchIds(any())).thenReturn(List.of(perm));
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
        assertThatThrownBy(() -> service.createRole(new OrgRoleSaveBO(10L, null, "正常名", null, java.util.Collections.singletonList(null))))
                .isInstanceOf(AppException.class).hasMessageContaining("权限ID不能为空");
    }
}
