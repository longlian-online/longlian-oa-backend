package online.longlian.app.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.enumeration.SortByTime;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.pojo.bo.project.ProjectSearchParamsBO;
import online.longlian.app.pojo.bo.project.ProjectSearchResultBO;
import online.longlian.app.pojo.entity.Project;
import online.longlian.common.enumeration.ProjectStatus;
import online.longlian.common.enumeration.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ProjectMapper 与 OrgMemberRoleMapper 数据层测试：验证 XML 动态 SQL、分页插件、逻辑删除、枚举 TypeHandler 及 record 映射。
 */
class ProjectMapperTest extends BaseApiTest {

    @Autowired
    private ProjectMapper projectMapper;

    @Autowired
    private OrgMemberRoleMapper orgMemberRoleMapper;

    @BeforeEach
    void setUpProjectData() {
        createUserWithOrganization(1L, "owner", "123456", "owner@example.com", 10L, 1L, "ORG_ADMIN");
        projectFixture().createProjectType(100L, 1L, "漫画", 1L);
        projectFixture().createProject(1001L, 1L, 100L, "星辰大海", 1L);
        projectFixture().createProject(1002L, 1L, 100L, "星辰企划", 1L);
        projectFixture().createDisabledProject(1003L, 1L, 100L, "星辰停用", 1L);
    }

    @Test
    void shouldPaginateXmlSearchAndPersistEnumUpdateAndSoftDelete() {
        ProjectSearchParamsBO params = ProjectSearchParamsBO.builder()
                .orgId(1L)
                .typeId(100L)
                .keyword("星辰")
                .matchPatterns(List.of("%星辰%"))
                .tagMatchPattern("%星辰%")
                .sortByTime(SortByTime.CREATE)
                .orderDir(SortDirection.DESC)
                .build();

        Page<ProjectSearchResultBO> page = projectMapper.selectSearchPage(new Page<>(1, 1), params);
        assertThat(page.getTotal()).isEqualTo(2L);
        assertThat(page.getRecords()).hasSize(1);
        assertThat(page.getRecords().get(0).getProject().getStatus()).isEqualTo(ProjectStatus.IN_PROGRESS);
        assertThat(page.getRecords().get(0).getProject().getResourceStatus()).isEqualTo(Status.ENABLED);

        LocalDateTime updatedAt = LocalDateTime.of(2026, 12, 17, 10, 0, 0);
        int updated = projectMapper.updateDefaultTaskTemplateId(1001L, 888L, updatedAt);
        assertThat(updated).isEqualTo(1);

        Project reloaded = projectMapper.selectById(1001L);
        assertThat(reloaded).isNotNull();
        assertThat(reloaded.getDefaultTaskTemplateId()).isEqualTo(888L);

        int deleted = projectMapper.deleteById(1001L);
        assertThat(deleted).isEqualTo(1);
        assertThat(projectMapper.selectById(1001L)).isNull();

        Integer softDeletedRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM `project` WHERE id = 1001 AND deleted_at IS NOT NULL",
                Integer.class);
        assertThat(softDeletedRows).isEqualTo(1);
    }

    @Test
    void shouldMapRecordCountsAndPermissionsFromXml() {
        Long roleId = jdbcTemplate.queryForObject(
                "SELECT id FROM `org_role` WHERE org_id = 1 AND deleted_at IS NULL LIMIT 1",
                Long.class);
        assertThat(roleId).isNotNull();

        List<OrgMemberRoleMapper.RoleMemberCount> counts =
                orgMemberRoleMapper.countActiveMembersByRoleIds(1L, List.of(roleId));
        assertThat(counts).hasSize(1);
        assertThat(counts.get(0).roleId()).isEqualTo(roleId);
        assertThat(counts.get(0).memberCount()).isEqualTo(1L);

        List<String> permissions = orgMemberRoleMapper.selectEnabledPermissionCodesByMemberId(1L, 10L);
        assertThat(permissions).isNotEmpty();
    }
}
