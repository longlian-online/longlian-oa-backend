package online.longlian.app.api.fixture;

import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;

/**
 * 工作流域 API / 数据层测试造数夹具，封装原子任务、项目、任务流、节点与任务实例的常用前置数据。
 */
public class WorkflowTestFixture {

    private final JdbcTemplate jdbcTemplate;

    public WorkflowTestFixture(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void createBaseTask(long id, long orgId, String name, long creatorId) {
        createBaseTask(id, orgId, name, "[]", creatorId);
    }

    public void createBaseTask(long id, long orgId, String name, String metaSchema, long creatorId) {
        jdbcTemplate.update(
                "INSERT INTO `base_task` (id, org_id, name, meta_schema, status, creator_id) VALUES (?, ?, ?, ?, 1, ?)",
                id, orgId, name, metaSchema, creatorId
        );
    }

    public void createItem(long id, long projectId, String title, long taskTemplateId, long creatorId) {
        jdbcTemplate.update(
                "INSERT INTO `item` (id, project_id, title, task_template_id, creator_id) VALUES (?, ?, ?, ?, ?)",
                id, projectId, title, taskTemplateId, creatorId
        );
    }

    public void createItemTaskFlow(long id, long itemId, long projectId, long taskTemplateId, String name) {
        jdbcTemplate.update(
                "INSERT INTO `item_task_flow` (id, item_id, project_id, task_template_id, name) VALUES (?, ?, ?, ?, ?)",
                id, itemId, projectId, taskTemplateId, name
        );
    }

    public void createItemTaskNode(long id, long flowId, long itemId, long projectId,
                                   long baseTaskId, String name, int sort, int parallelSort) {
        createItemTaskNode(id, flowId, itemId, projectId, baseTaskId, name, "[]", sort, parallelSort);
    }

    public void createItemTaskNode(long id, long flowId, long itemId, long projectId,
                                   long baseTaskId, String name, String metaSchema, int sort, int parallelSort) {
        jdbcTemplate.update(
                "INSERT INTO `item_task_node` "
                        + "(id, item_task_flow_id, item_id, project_id, base_task_id, name, meta_schema, sort, parallel_sort) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, flowId, itemId, projectId, baseTaskId, name, metaSchema, sort, parallelSort
        );
    }

    public void createTaskInstance(long id, long projectId, long itemId, long nodeId, long flowId, int status) {
        jdbcTemplate.update(
                "INSERT INTO `task_instance` "
                        + "(id, project_id, item_id, item_task_node_id, task_flow_id, status) VALUES (?, ?, ?, ?, ?, ?)",
                id, projectId, itemId, nodeId, flowId, status
        );
    }

    public void createClaimedTaskInstance(long id, long projectId, long itemId, long nodeId, long flowId,
                                          long assigneeId, LocalDateTime claimedAt) {
        jdbcTemplate.update(
                "INSERT INTO `task_instance` "
                        + "(id, project_id, item_id, item_task_node_id, task_flow_id, assignee_id, status, claimed_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, 2, ?)",
                id, projectId, itemId, nodeId, flowId, assigneeId, claimedAt
        );
    }
}
