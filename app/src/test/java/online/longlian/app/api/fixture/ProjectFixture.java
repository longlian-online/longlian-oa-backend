package online.longlian.app.api.fixture;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 企划域 API / 数据层测试造数夹具，统一封装高频基础表插入，减少测试类中的重复裸 SQL。
 */
public class ProjectFixture {

    private final JdbcTemplate jdbcTemplate;

    public ProjectFixture(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void createProjectType(long id, long orgId, String name, long creatorId) {
        jdbcTemplate.update(
                "INSERT INTO `project_type` (id, org_id, name, status, creator_id) VALUES (?, ?, ?, 1, ?)",
                id, orgId, name, creatorId
        );
    }

    public void createProject(long id, long orgId, long typeId, String title, long creatorId) {
        jdbcTemplate.update(
                "INSERT INTO `project` (id, org_id, type_id, title, creator_id, leader_id) VALUES (?, ?, ?, ?, ?, ?)",
                id, orgId, typeId, title, creatorId, creatorId
        );
    }

    public void createDisabledProject(long id, long orgId, long typeId, String title, long creatorId) {
        jdbcTemplate.update(
                "INSERT INTO `project` (id, org_id, type_id, title, creator_id, leader_id, resource_status) VALUES (?, ?, ?, ?, ?, ?, 0)",
                id, orgId, typeId, title, creatorId, creatorId
        );
    }

    public void addToWorkshop(long id, long orgId, long projectId, long userId) {
        jdbcTemplate.update(
                "INSERT INTO `project_workshop` (id, org_id, project_id, user_id) VALUES (?, ?, ?, ?)",
                id, orgId, projectId, userId
        );
    }
}
