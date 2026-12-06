package online.longlian.app.service.rbac;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.mapper.OrgPermissionMapper;
import online.longlian.app.mapper.OrgRolePermissionMapper;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgPermissionCreateBO;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgPermissionQueryBO;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgPermissionResultBO;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgPermissionUpdateBO;
import online.longlian.app.pojo.entity.OrgPermission;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrgPermissionServiceTest {

    @Mock
    private OrgPermissionMapper orgPermissionMapper;
    @Mock
    private OrgRolePermissionMapper orgRolePermissionMapper;

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-06T00:00:00Z"), ZoneOffset.UTC);
    private OrgPermissionService service;

    @BeforeEach
    void setUp() {
        service = new OrgPermissionService(orgPermissionMapper, orgRolePermissionMapper, clock);
    }

    @Test
    void shouldListPermissionsWithRoleUsageCounts() {
        OrgPermission p1 = OrgPermission.builder()
                .id(1L).code("org:projects").name("企划管理").groupName("内容与配置").sortOrder(10).status(Status.ENABLED).build();
        OrgPermission p2 = OrgPermission.builder()
                .id(2L).code("org:files").name("文件管理").groupName("内容与配置").sortOrder(20).status(Status.DISABLED).build();
        when(orgPermissionMapper.listOrdered(null, null, null)).thenReturn(List.of(p1, p2));
        when(orgRolePermissionMapper.countActiveRolesByPermissionIds(List.of(1L, 2L)))
                .thenReturn(List.of(new OrgRolePermissionMapper.PermissionUsageCount(1L, 3L)));

        List<OrgPermissionResultBO> result = service.listForAdmin(new OrgPermissionQueryBO(null, null, null));

        assertThat(result).hasSize(2);
        assertThat(result.get(0).usedRoleCount()).isEqualTo(3L);
        assertThat(result.get(1).usedRoleCount()).isZero();
    }

    @Test
    void shouldCreatePermissionAndRejectInvalidOrDuplicateCode() {
        assertThatThrownBy(() -> service.create(new OrgPermissionCreateBO("INVALID", "坏码", "分组", null, 1)))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("格式不合法");

        when(orgPermissionMapper.findByCode("org:custom")).thenReturn(OrgPermission.builder().id(9L).code("org:custom").build());
        assertThatThrownBy(() -> service.create(new OrgPermissionCreateBO("org:custom", "自定义", "分组", null, 1)))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("已存在");

        when(orgPermissionMapper.findByCode("org:new-page")).thenReturn(null);
        OrgPermissionResultBO created = service.create(new OrgPermissionCreateBO("org:new-page", "新页面", "扩展", "说明", 50));
        assertThat(created.code()).isEqualTo("org:new-page");
        assertThat(created.status()).isEqualTo(Status.ENABLED);
        verify(orgPermissionMapper).insert(any(OrgPermission.class));
    }

    @Test
    void shouldUpdateMetadataAndToggleStatus() {
        OrgPermission existing = OrgPermission.builder()
                .id(1L).code("org:projects").name("旧名").groupName("旧组").sortOrder(10).status(Status.ENABLED).build();
        when(orgPermissionMapper.selectById(1L)).thenReturn(existing);
        when(orgRolePermissionMapper.countActiveRolesByPermissionId(1L)).thenReturn(2L);

        OrgPermissionResultBO updated = service.update(new OrgPermissionUpdateBO(1L, "新名", "新组", "新说明", 15));
        assertThat(updated.code()).isEqualTo("org:projects");
        assertThat(updated.name()).isEqualTo("新名");
        assertThat(updated.usedRoleCount()).isEqualTo(2L);

        service.updateStatus(1L, Status.DISABLED);
        assertThat(existing.getStatus()).isEqualTo(Status.DISABLED);
    }

    @Test
    void shouldRejectDeleteWhenReferencedAndDeleteWhenUnused() {
        OrgPermission existing = OrgPermission.builder().id(1L).code("org:projects").build();
        when(orgPermissionMapper.selectById(1L)).thenReturn(existing);
        when(orgRolePermissionMapper.countActiveRolesByPermissionId(1L)).thenReturn(1L);

        assertThatThrownBy(() -> service.delete(1L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("已被组织角色引用");

        when(orgRolePermissionMapper.countActiveRolesByPermissionId(1L)).thenReturn(0L);
        service.delete(1L);
        verify(orgPermissionMapper).deleteById(1L);
    }

    @Test
    void shouldHandleEmptyListsValidationAndDuplicateKeyExceptions() {
        when(orgPermissionMapper.listOrdered(null, null, null)).thenReturn(List.of());
        assertThat(service.listForAdmin(new OrgPermissionQueryBO(null, null, null))).isEmpty();

        OrgPermission enabled = OrgPermission.builder()
                .id(1L).code("org:projects").name("企划管理").groupName("内容与配置").sortOrder(10).status(Status.ENABLED).build();
        when(orgPermissionMapper.listEnabledOrdered()).thenReturn(List.of(enabled));
        assertThat(service.listEnabledForOrgAdmin()).hasSize(1);

        assertThatThrownBy(() -> service.create(new OrgPermissionCreateBO("  ", "名称", "分组", null, 0)))
                .isInstanceOf(AppException.class).hasMessageContaining("权限编码不能为空");
        assertThatThrownBy(() -> service.create(new OrgPermissionCreateBO("org:ok", " ", "分组", null, 0)))
                .isInstanceOf(AppException.class).hasMessageContaining("权限名称不能为空");
        assertThatThrownBy(() -> service.create(new OrgPermissionCreateBO("org:ok", "a".repeat(51), "分组", null, 0)))
                .isInstanceOf(AppException.class).hasMessageContaining("长度不能超过50");
        assertThatThrownBy(() -> service.create(new OrgPermissionCreateBO("org:ok", "名称", "分组", "d".repeat(201), 0)))
                .isInstanceOf(AppException.class).hasMessageContaining("长度不能超过200");

        when(orgPermissionMapper.findByCode("org:race")).thenReturn(null);
        when(orgPermissionMapper.insert(any(OrgPermission.class)))
                .thenThrow(new org.springframework.dao.DuplicateKeyException("dup"));
        assertThatThrownBy(() -> service.create(new OrgPermissionCreateBO("org:race", "并发", "分组", null, null)))
                .isInstanceOf(AppException.class).hasMessageContaining("已存在");

        assertThatThrownBy(() -> service.updateStatus(1L, null))
                .isInstanceOf(AppException.class).hasMessageContaining("状态不能为空");
        when(orgPermissionMapper.selectById(999L)).thenReturn(null);
        assertThatThrownBy(() -> service.updateStatus(999L, Status.DISABLED))
                .isInstanceOf(AppException.class).hasMessageContaining("权限不存在");

        when(orgPermissionMapper.selectById(1L)).thenReturn(enabled);
        service.updateStatus(1L, Status.ENABLED);
    }
}
