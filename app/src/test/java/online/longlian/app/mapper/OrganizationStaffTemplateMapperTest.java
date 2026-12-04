package online.longlian.app.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.pojo.entity.OrganizationStaffTemplate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * OrganizationStaffTemplateMapper 数据层测试（归入 -Papi-test，验证排序、分页、软删除与默认标记更新）。
 */
class OrganizationStaffTemplateMapperTest extends BaseApiTest {

    @Autowired
    private OrganizationStaffTemplateMapper staffTemplateMapper;

    @Autowired
    private OrganizationMemberMapper organizationMemberMapper;

    @Test
    void shouldOrderFilterCountAndToggleDefaultCorrectly() {
        assertThat(organizationMemberMapper.selectStaffNamesByOrgIdAndUserIds(10L, List.of())).isEmpty();
        assertThat(organizationMemberMapper.selectStaffNamesByOrgIdAndUserIds(10L, null)).isEmpty();

        LocalDateTime t1 = LocalDateTime.of(2026, 12, 1, 10, 0);
        LocalDateTime t2 = LocalDateTime.of(2026, 12, 2, 10, 0);
        LocalDateTime t3 = LocalDateTime.of(2026, 12, 3, 10, 0);

        staffTemplateMapper.insert(entity(1L, 10L, "模板A", (byte) 0, 20, t1));
        staffTemplateMapper.insert(entity(2L, 10L, "模板B", (byte) 1, 1, t2));
        staffTemplateMapper.insert(entity(3L, 10L, "模板C", (byte) 0, 20, t3));
        staffTemplateMapper.insert(entity(4L, 20L, "他组模板", (byte) 1, 99, t3));

        // 软删除一条并验证不计入 count / exists / list
        staffTemplateMapper.insert(entity(5L, 10L, "已删模板", (byte) 0, 99, t3));
        staffTemplateMapper.deleteById(5L);

        assertThat(staffTemplateMapper.countByOrgId(10L)).isEqualTo(3L);
        assertThat(staffTemplateMapper.existsByOrgIdAndName(10L, "已删模板", null)).isFalse();
        assertThat(staffTemplateMapper.existsByOrgIdAndName(10L, "模板A", null)).isTrue();
        assertThat(staffTemplateMapper.existsByOrgIdAndName(10L, "模板A", 1L)).isFalse();

        List<OrganizationStaffTemplate> ordered = staffTemplateMapper.selectListByOrgOrdered(10L);
        assertThat(ordered).extracting(OrganizationStaffTemplate::getId)
                .containsExactly(2L, 1L, 3L);

        Page<OrganizationStaffTemplate> descPage = staffTemplateMapper.selectPageByOrg(
                new Page<>(1, 10), 10L, "模板", SortDirection.DESC);
        assertThat(descPage.getTotal()).isEqualTo(3L);
        assertThat(descPage.getRecords()).extracting(OrganizationStaffTemplate::getId)
                .containsExactly(3L, 2L, 1L);

        Page<OrganizationStaffTemplate> ascPage = staffTemplateMapper.selectPageByOrg(
                new Page<>(1, 10), 10L, null, SortDirection.ASC);
        assertThat(ascPage.getRecords()).extracting(OrganizationStaffTemplate::getId)
                .containsExactly(1L, 2L, 3L);

        // 切换默认标记
        LocalDateTime now = LocalDateTime.of(2026, 12, 4, 12, 0);
        staffTemplateMapper.clearDefaultByOrgId(10L, now);
        staffTemplateMapper.setDefaultById(3L, now);

        List<OrganizationStaffTemplate> afterToggle = staffTemplateMapper.selectListByOrgOrdered(10L);
        assertThat(afterToggle).extracting(OrganizationStaffTemplate::getId)
                .containsExactly(3L, 1L, 2L);
        assertThat(afterToggle.get(0).getIsDefault()).isEqualTo((byte) 1);
        assertThat(afterToggle.get(2).getIsDefault()).isEqualTo((byte) 0);
    }

    private OrganizationStaffTemplate entity(
            Long id, Long orgId, String name, byte isDefault, int priority, LocalDateTime createdAt) {
        return OrganizationStaffTemplate.builder()
                .id(id).orgId(orgId).name(name).description("")
                .groupMode("BY_TASK_NAME").nameSource("STAFF_NAME_FALLBACK_NICKNAME")
                .includeScope("ALL_CLAIMED").headerTemplate("")
                .itemTemplate("{taskName}：{members}").footerTemplate("")
                .memberSeparator("、").itemSeparator("\n\n")
                .isDefault(isDefault).priority(priority).creatorId(1L)
                .createdAt(createdAt).updatedAt(createdAt)
                .build();
    }
}
