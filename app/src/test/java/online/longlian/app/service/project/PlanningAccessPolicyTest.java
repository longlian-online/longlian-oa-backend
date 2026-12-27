package online.longlian.app.service.project;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import online.longlian.app.common.enumeration.OrgPermission;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.service.rbac.OrgRbacService;
import online.longlian.common.enumeration.Status;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlanningAccessPolicyTest {

    @Mock
    private ProjectMapper projectMapper;
    @Mock
    private online.longlian.app.mapper.ProjectMaintainerMapper projectMaintainerMapper;
    @Mock
    private OrgRbacService orgRbacService;

    private PlanningAccessPolicy policy;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Project.class);
        policy = new PlanningAccessPolicy(projectMapper, projectMaintainerMapper, orgRbacService);
    }

    @Test
    void isManager_creatorReturnsTrueWithoutCheckingOrgAdmin() {
        assertThat(policy.isManager(10L, 10L, 1L)).isTrue();
        verifyNoInteractions(orgRbacService);
    }

    @Test
    void hasPlanningOverride_delegatesToOrgRbacService() {
        when(orgRbacService.hasPermission(1L, 20L, OrgPermission.PLANNING_OVERRIDE)).thenReturn(true);
        when(orgRbacService.hasPermission(1L, 30L, OrgPermission.PLANNING_OVERRIDE)).thenReturn(false);

        assertThat(policy.hasPlanningOverride(1L, 20L)).isTrue();
        assertThat(policy.hasPlanningOverride(1L, 30L)).isFalse();
    }

    @Test
    void isManager_orgAdminReturnsTrueAndRegularMemberReturnsFalse() {
        when(orgRbacService.hasPermission(1L, 20L, OrgPermission.PLANNING_OVERRIDE)).thenReturn(true);
        when(orgRbacService.hasPermission(1L, 30L, OrgPermission.PLANNING_OVERRIDE)).thenReturn(false);

        Project project = Project.builder().id(100L).orgId(1L).creatorId(10L).leaderId(10L).resourceStatus(Status.ENABLED).build();
        assertThat(policy.isManager(project, 20L)).isTrue();
        assertThat(policy.isManager(project, 30L)).isFalse();
    }

    @Test
    void maintainer_canManageButCannotAdminister() {
        Project project = Project.builder().id(100L).orgId(1L).creatorId(10L).leaderId(10L).resourceStatus(Status.ENABLED).build();
        when(projectMaintainerMapper.existsByProjectIdAndUserId(100L, 40L)).thenReturn(true);
        when(orgRbacService.hasPermission(1L, 40L, OrgPermission.PLANNING_OVERRIDE)).thenReturn(false);

        assertThat(policy.canManage(project, 40L, false)).isTrue();
        assertThat(policy.canManage(project, 40L, true)).isTrue();
        assertThat(policy.canAdminister(project, 40L, true)).isFalse();
        assertThat(policy.canAdminister(project, 40L, false)).isFalse();
        assertThatThrownBy(() -> policy.requireAdminister(project, 40L, true, "无权操作"))
                .isInstanceOf(AppException.class);
    }

    @Test
    void requireManager_throwsWhenNotManager() {
        policy.requireManager(10L, 10L, 1L);
        policy.requireManager(10L, 10L, 1L, "仅企划负责人可删除企划");

        when(orgRbacService.hasPermission(1L, 30L, OrgPermission.PLANNING_OVERRIDE)).thenReturn(false);

        assertThatThrownBy(() -> policy.requireManager(10L, 30L, 1L))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getCode())
                .isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());

        assertThatThrownBy(() -> policy.requireManager(10L, 30L, 1L, "仅企划负责人可删除企划"))
                .isInstanceOf(AppException.class)
                .hasMessage("仅企划负责人可删除企划");
    }

    @Test
    void requireVisibleProject_validatesExistenceOrgAndStatus() {
        Project enabled = Project.builder().id(100L).orgId(1L).creatorId(10L).leaderId(10L).resourceStatus(Status.ENABLED).build();
        when(projectMapper.selectById(100L)).thenReturn(enabled);
        assertThat(policy.requireVisibleProject(100L, 1L)).isSameAs(enabled);

        when(projectMapper.selectById(101L)).thenReturn(null);
        assertThatThrownBy(() -> policy.requireVisibleProject(101L, 1L))
                .isInstanceOf(AppException.class)
                .hasMessage("企划不存在");

        Project otherOrg = Project.builder().id(102L).orgId(2L).creatorId(10L).leaderId(10L).resourceStatus(Status.ENABLED).build();
        when(projectMapper.selectById(102L)).thenReturn(otherOrg);
        assertThatThrownBy(() -> policy.requireVisibleProject(102L, 1L))
                .isInstanceOf(AppException.class)
                .hasMessage("企划不存在");

        Project disabled = Project.builder().id(103L).orgId(1L).creatorId(10L).leaderId(10L).resourceStatus(Status.DISABLED).build();
        when(projectMapper.selectById(103L)).thenReturn(disabled);
        assertThatThrownBy(() -> policy.requireVisibleProject(103L, 1L))
                .isInstanceOf(AppException.class)
                .hasMessage("企划不存在");
    }

    @Test
    void lockManagedProject_locksAndChecksPermission() {
        Project enabled = Project.builder().id(100L).orgId(1L).creatorId(10L).leaderId(10L).resourceStatus(Status.ENABLED).build();
        when(projectMapper.selectByIdForUpdate(100L)).thenReturn(enabled);
        when(orgRbacService.hasPermission(1L, 20L, OrgPermission.PLANNING_OVERRIDE)).thenReturn(true);
        when(orgRbacService.hasPermission(1L, 30L, OrgPermission.PLANNING_OVERRIDE)).thenReturn(false);

        assertThat(policy.lockManagedProject(100L, 20L, 1L)).isSameAs(enabled);
        assertThat(policy.lockManagedProject(100L, 10L, 1L, "无权操作")).isSameAs(enabled);
        assertThatThrownBy(() -> policy.lockManagedProject(100L, 30L, 1L, "无权操作"))
                .isInstanceOf(AppException.class)
                .hasMessage("无权操作");
    }

    @Test
    void lockEnabledProject_missingOrDisabledThrows() {
        when(projectMapper.selectByIdForUpdate(any())).thenReturn(null);
        assertThatThrownBy(() -> policy.lockEnabledProject(999L, 1L))
                .isInstanceOf(AppException.class)
                .hasMessage("企划不存在");
    }
}
