package online.longlian.app.api.orgadmin;

import online.longlian.app.api.BaseApiTest;
import online.longlian.app.api.CosCdnApiTest;
import online.longlian.app.common.result.ResultCode;
import online.longlian.common.enumeration.FileProcessStatus;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;

@CosCdnApiTest
public class OrgFileApiTest extends BaseApiTest {

    private static final String SCHEMA = """
            [{"key":"script","label":"译稿","type":"file","required":true,"options":[]},\
            {"key":"note","label":"备注","type":"text","required":false,"options":[]}]""";

    @Test
    void shouldListProjectsItemsAndCurrentSubmissionFile() {
        String token = admin();
        insertProject(1L, 1L, "白企划");
        insertProject(2L, 1L, "阿企划");
        insertProject(3L, 1L, "停用企划");
        jdbcTemplate.update("UPDATE project SET resource_status = 0 WHERE id = 3");
        jdbcTemplate.update(
                "INSERT INTO project_type (id, org_id, name, priority, status, creator_id) VALUES (7, 1, '漫画', 0, 1, 1)");
        jdbcTemplate.update("UPDATE project SET type_id = 7 WHERE org_id = 1");
        jdbcTemplate.update(
                "INSERT INTO project (id, org_id, type_id, title, creator_id, deleted_at) VALUES (4, 1, 7, '已删企划', 1, NOW())");
        jdbcTemplate.update(
                "INSERT INTO project (id, org_id, type_id, title, creator_id) VALUES (5, 2, 0, '外组织企划', 1)");
        jdbcTemplate.update(
                "INSERT INTO item (id, project_id, title, sort, task_template_id, creator_id) VALUES (11, 2, '第二话', 2, 1, 1)");
        jdbcTemplate.update(
                "INSERT INTO item (id, project_id, title, sort, task_template_id, creator_id) VALUES (10, 2, '第一话', 1, 1, 1)");
        insertNodeAndTask();
        jdbcTemplate.update(
                "INSERT INTO task_submission (id, project_id, item_id, task_instance_id, item_task_node_id, submitter_id, version_no, metadata, status) "
                        + "VALUES (1, 2, 10, 8, 7, 1, 1, ?, 2), (2, 2, 10, 8, 7, 1, 2, ?, 1)",
                "{\"script\":{\"fileId\":\"102\"},\"note\":\"旧\"}",
                "{\"script\":{\"fileId\":\"101\"},\"note\":\"新\"}");
        insertTaskResource(101L, 8L);
        insertTaskResource(102L, 8L);

        authRequest(token).get("/orgadmin/files").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1))
                .body("data.entries.name", equalTo(java.util.List.of("漫画")))
                .body("data.entries.kind", equalTo(java.util.List.of("FOLDER")));

        authRequest(token).queryParam("typeId", 7).get("/orgadmin/files").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.typeName", equalTo("漫画"))
                .body("data.total", equalTo(3))
                .body("data.entries.name", containsInAnyOrder("阿企划", "白企划", "停用企划"))
                .body("data.entries.kind", containsInAnyOrder("FOLDER", "FOLDER", "FOLDER"));

        authRequest(token).queryParam("projectId", 2).get("/orgadmin/files").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.projectTitle", equalTo("阿企划"))
                .body("data.total", equalTo(2))
                .body("data.entries.name", equalTo(java.util.List.of("第一话", "第二话")));

        authRequest(token).queryParam("projectId", 2).queryParam("itemId", 10).get("/orgadmin/files")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.itemTitle", equalTo("第一话"))
                .body("data.total", equalTo(2))
                .body("data.entries", hasSize(2))
                .body("data.entries[0].fileId", equalTo("101"))
                .body("data.entries[0].versionNo", equalTo(2))
                .body("data.entries[1].fileId", equalTo("102"))
                .body("data.entries[1].versionNo", equalTo(1))
                .body("data.entries[1].name", equalTo("成果102.pdf"))
                .body("data.entries[0].kind", equalTo("FILE"))
                .body("data.entries[0].name", equalTo("成果101.pdf"))
                .body("data.entries[0].taskName", equalTo("翻译"))
                .body("data.entries[0].fieldLabel", equalTo("译稿"))
                .body("data.entries[0].availability", equalTo("available"))
                .body("data.entries[0].submitterName", equalTo("orgadmin"))
                .body("data.entries[0].taskInstanceId", equalTo("8"));
    }

    @Test
    void shouldDownloadCurrentSubmissionFile() {
        String token = admin();
        insertProject(2L, 1L, "阿企划");
        jdbcTemplate.update(
                "INSERT INTO item (id, project_id, title, sort, task_template_id, creator_id) VALUES (10, 2, '第一话', 1, 1, 1)");
        insertNodeAndTask();
        jdbcTemplate.update(
                "INSERT INTO task_submission (id, project_id, item_id, task_instance_id, item_task_node_id, submitter_id, version_no, metadata, status) "
                        + "VALUES (2, 2, 10, 8, 7, 1, 1, ?, 1)",
                "{\"script\":{\"fileId\":\"101\"},\"note\":\"新\"}");
        insertTaskResource(101L, 8L);

        var download = authRequest(token).get("/orgadmin/files/tasks/8/attachments/101/download");
        download.then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()));
        URI uri = URI.create(download.jsonPath().getString("data.readUrl"));
        assertThat(uri.getHost()).isEqualTo("static.example.com");
        assertThat(uri.getRawPath()).isEqualTo("/task_submit/101.pdf");
    }

    @Test
    void shouldExpandFilesUnderAnItemWithoutNesting() {
        String token = admin();
        insertProject(2L, 1L, "阿企划");
        jdbcTemplate.update(
                "INSERT INTO item (id, project_id, title, sort, task_template_id, creator_id) VALUES (11, 2, '第二话', 2, 1, 1)");
        jdbcTemplate.update(
                "INSERT INTO item (id, project_id, title, sort, task_template_id, creator_id) VALUES (10, 2, '第一话', 1, 1, 1)");
        insertNodeAndTask();
        jdbcTemplate.update(
                "INSERT INTO task_submission (id, project_id, item_id, task_instance_id, item_task_node_id, submitter_id, version_no, metadata, status) "
                        + "VALUES (2, 2, 10, 8, 7, 1, 1, ?, 1)",
                "{\"script\":{\"fileId\":\"101\"},\"note\":\"新\"}");
        insertTaskResource(101L, 8L);

        var download = authRequest(token)
                .body(java.util.Map.of("targets", java.util.List.of(
                        java.util.Map.of("kind", "PROJECT", "projectId", "2"),
                        java.util.Map.of(
                                "kind", "FILE",
                                "taskInstanceId", "8",
                                "fileId", "101",
                                "fieldKey", "script"))))
                .post("/orgadmin/files/expansions");
        download.then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.files", hasSize(1))
                .body("data.files[0].taskInstanceId", equalTo("8"))
                .body("data.files[0].fieldKey", equalTo("script"))
                .body("data.files[0].fileId", equalTo("101"))
                .body("data.files[0].fileName", equalTo("成果101.pdf"))
                .body("data.files[0].projectTitle", equalTo("阿企划"))
                .body("data.files[0].itemTitle", equalTo("第一话"))
                .body("data.files[0].taskName", equalTo("翻译"))
                .body("data.files[0].fieldLabel", equalTo("译稿"))
                .body("data.files[0].versionNo", equalTo(1))
                .body("data.files[0].readUrl", nullValue());

        authRequest(token)
                .body(java.util.Map.of("targets", java.util.List.of(
                        java.util.Map.of("kind", "TASK", "projectId", "2", "taskId", "1"))))
                .post("/orgadmin/files/expansions")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.files", hasSize(1))
                .body("data.files[0].fileId", equalTo("101"));

        authRequest(token)
                .body(java.util.Map.of("targets", java.util.List.of(
                        java.util.Map.of(
                                "kind", "FILE",
                                "taskInstanceId", "8",
                                "fileId", "100",
                                "fieldKey", "script"))))
                .post("/orgadmin/files/expansions")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.DATA_NOT_EXIT.getCode()));
        authRequest(token)
                .body(java.util.Map.of("targets", java.util.List.of()))
                .post("/orgadmin/files/expansions")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    @Test
    void shouldFailListFilesWithoutAuth() {
        request().get("/orgadmin/files").then().statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }

    @Test
    void shouldFailListFilesWithInvalidProjectId() {
        String token = admin();
        authRequest(token).queryParam("projectId", "abc").get("/orgadmin/files").then().statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    @Test
    void shouldFailWhenProjectOrItemDoesNotMatch() {
        String token = admin();
        insertProject(1L, 1L, "白企划");
        insertProject(2L, 1L, "阿企划");
        jdbcTemplate.update(
                "INSERT INTO item (id, project_id, title, sort, task_template_id, creator_id) VALUES (10, 2, '第一话', 1, 1, 1)");

        authRequest(token).queryParam("projectId", 9).get("/orgadmin/files").then().statusCode(200)
                .body("code", equalTo(ResultCode.DATA_NOT_EXIT.getCode()));
        authRequest(token).queryParam("projectId", 1).queryParam("itemId", 10).get("/orgadmin/files")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.DATA_NOT_EXIT.getCode()))
                .body("data", nullValue());
    }

    @Test
    void shouldBrowseByTypeAndByItem() {
        String token = admin();
        jdbcTemplate.update(
                "INSERT INTO project_type (id, org_id, name, priority, status, creator_id) VALUES (1, 1, '小说', 1, 1, 1)");
        jdbcTemplate.update(
                "INSERT INTO project_type (id, org_id, name, priority, status, creator_id) VALUES (2, 1, '漫画', 5, 1, 1)");
        jdbcTemplate.update(
                "INSERT INTO project_type (id, org_id, name, priority, status, creator_id) VALUES (3, 1, '停用类型', 5, 0, 1)");
        jdbcTemplate.update(
                "INSERT INTO project_type (id, org_id, name, priority, status, creator_id) VALUES (4, 2, '外组织', 9, 1, 1)");
        jdbcTemplate.update(
                "INSERT INTO project_type (id, org_id, name, priority, status, creator_id, deleted_at) VALUES (5, 1, '已删类型', 9, 1, 1, NOW())");
        jdbcTemplate.update(
                "INSERT INTO project (id, org_id, type_id, title, creator_id) VALUES (1, 1, 2, '白企划', 1)");
        jdbcTemplate.update(
                "INSERT INTO project (id, org_id, type_id, title, creator_id) VALUES (2, 1, 2, '阿企划', 1)");
        jdbcTemplate.update(
                "INSERT INTO project (id, org_id, type_id, title, creator_id) VALUES (3, 1, 1, '小说企划', 1)");
        jdbcTemplate.update(
                "INSERT INTO item (id, project_id, title, sort, task_template_id, creator_id) VALUES (10, 2, '第一话', 1, 1, 1)");
        jdbcTemplate.update(
                "INSERT INTO item (id, project_id, title, sort, task_template_id, creator_id) VALUES (11, 1, '序章', 1, 1, 1)");
        insertNodeAndTask();
        jdbcTemplate.update(
                "INSERT INTO task_submission (id, project_id, item_id, task_instance_id, item_task_node_id, submitter_id, version_no, metadata, status) "
                        + "VALUES (2, 2, 10, 8, 7, 1, 1, ?, 1)",
                "{\"script\":{\"fileId\":\"101\"},\"note\":\"新\"}");
        insertTaskResource(101L, 8L);

        authRequest(token).get("/orgadmin/files").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(3))
                .body("data.entries.name", equalTo(java.util.List.of("漫画", "停用类型", "小说")));

        authRequest(token).queryParam("typeId", 2).get("/orgadmin/files")
                .then().statusCode(200)
                .body("data.typeId", equalTo("2"))
                .body("data.typeName", equalTo("漫画"))
                .body("data.projectId", nullValue())
                .body("data.entries.kind", equalTo(java.util.List.of("FOLDER", "FOLDER")))
                .body("data.entries.name", equalTo(java.util.List.of("阿企划", "白企划")));

        authRequest(token).queryParam("typeId", 1).get("/orgadmin/files")
                .then().statusCode(200)
                .body("data.typeName", equalTo("小说"))
                .body("data.total", equalTo(1))
                .body("data.entries.name", equalTo(java.util.List.of("小说企划")));

        jdbcTemplate.update(
                "INSERT INTO base_task (id, org_id, name, status, creator_id) VALUES (20, 1, '停用任务', 0, 1)");
        jdbcTemplate.update(
                "INSERT INTO base_task (id, org_id, name, status, creator_id, deleted_at) VALUES (21, 1, '已删任务', 1, 1, NOW())");
        jdbcTemplate.update(
                "INSERT INTO item_task_node (id, item_task_flow_id, item_id, project_id, base_task_id, name, sort, parallel_sort) "
                        + "VALUES (12, 1, 10, 2, 20, '停用任务', 2, 1), (13, 1, 10, 2, 21, '已删任务', 3, 1)");

        authRequest(token).queryParam("typeId", 2).queryParam("projectId", 2).queryParam("view", "task")
                .get("/orgadmin/files")
                .then().statusCode(200)
                .body("data.entries.name", equalTo(java.util.List.of("翻译", "停用任务", "已删任务")))
                .body("data.entries.id", equalTo(java.util.List.of("1", "20", "21")));

        authRequest(token).queryParam("typeId", 2).queryParam("projectId", 2)
                .queryParam("view", "task").queryParam("taskId", 1)
                .get("/orgadmin/files")
                .then().statusCode(200)
                .body("data.taskName", equalTo("翻译"))
                .body("data.entries[0].kind", equalTo("FILE"))
                .body("data.entries[0].name", equalTo("成果101.pdf"))
                .body("data.entries[0].subtitle", equalTo("第一话"));

        authRequest(token).queryParam("typeId", 2).queryParam("projectId", 2).get("/orgadmin/files")
                .then().statusCode(200)
                .body("data.entries.name", equalTo(java.util.List.of("第一话")));

        authRequest(token).queryParam("view", "nope").get("/orgadmin/files").then().statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    @Test
    void shouldFailWhenMemberIsNotManager() {
        createUserWithOrganization(1L, "regular", "123456", "regular@example.com", 1L, 1L, "ORG_USER");
        authRequest(loginAs("regular", "123456")).get("/orgadmin/files").then().statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
    }

    @Test
    void shouldFailDownloadForRejectedOrForeignFile() {
        String token = admin();
        insertProject(2L, 1L, "阿企划");
        jdbcTemplate.update(
                "INSERT INTO item (id, project_id, title, sort, task_template_id, creator_id) VALUES (10, 2, '第一话', 1, 1, 1)");
        insertNodeAndTask();
        jdbcTemplate.update(
                "INSERT INTO task_submission (id, project_id, item_id, task_instance_id, item_task_node_id, submitter_id, version_no, metadata, status) "
                        + "VALUES (1, 2, 10, 8, 7, 1, 1, ?, 2), (2, 2, 10, 8, 7, 1, 2, ?, 1)",
                "{\"script\":{\"fileId\":\"102\"}}",
                "{\"script\":{\"fileId\":\"101\"}}");
        insertTaskResource(101L, 8L);
        insertTaskResource(102L, 8L);
        jdbcTemplate.update(
                "INSERT INTO project (id, org_id, type_id, title, creator_id) VALUES (6, 2, 0, '外组织企划', 1)");
        jdbcTemplate.update(
                "INSERT INTO task_instance (id, project_id, item_id, item_task_node_id, task_flow_id, status) VALUES (9, 6, 10, 7, 1, 3)");

        authRequest(token).get("/orgadmin/files/tasks/8/attachments/102/download").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
        authRequest(token).get("/orgadmin/files/tasks/9/attachments/101/download").then().statusCode(200)
                .body("code", equalTo(ResultCode.DATA_NOT_EXIT.getCode()));
    }

    @Test
    void shouldDiscardCurrentFileWhenNothingElseReferencesIt() {
        String token = admin();
        insertProject(2L, 1L, "阿企划");
        jdbcTemplate.update(
                "INSERT INTO item (id, project_id, title, sort, task_template_id, creator_id) VALUES (10, 2, '第一话', 1, 1, 1)");
        insertNodeAndTask();
        jdbcTemplate.update(
                "INSERT INTO task_submission (id, project_id, item_id, task_instance_id, item_task_node_id, submitter_id, version_no, metadata, status) "
                        + "VALUES (2, 2, 10, 8, 7, 1, 1, ?, 1)",
                "{\"script\":{\"fileId\":\"101\"},\"note\":\"新\"}");
        insertTaskResource(101L, 8L);

        authRequest(token).queryParam("fieldKey", "script")
                .delete("/orgadmin/files/tasks/8/attachments/101").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        assertThat(jdbcTemplate.queryForObject("SELECT metadata FROM task_submission WHERE id = 2", String.class))
                .contains("101");
        assertThat(jdbcTemplate.queryForObject("SELECT process_status FROM resource WHERE id = 101", Integer.class))
                .isEqualTo(FileProcessStatus.Deprecated.getCode());
        assertThat(jdbcTemplate.queryForObject("SELECT deprecated_at FROM resource WHERE id = 101", Object.class))
                .isNotNull();
        authRequest(token).queryParam("projectId", 2).queryParam("itemId", 10).get("/orgadmin/files")
                .then().body("data.entries", hasSize(0));
    }

    @Test
    void shouldFailDiscardWhenFileIsStillUsedAsCover() {
        String token = admin();
        insertProject(2L, 1L, "阿企划");
        jdbcTemplate.update("UPDATE project SET cover_file_id = 101 WHERE id = 2");
        jdbcTemplate.update(
                "INSERT INTO item (id, project_id, title, sort, task_template_id, creator_id) VALUES (10, 2, '第一话', 1, 1, 1)");
        insertNodeAndTask();
        jdbcTemplate.update(
                "INSERT INTO task_submission (id, project_id, item_id, task_instance_id, item_task_node_id, submitter_id, version_no, metadata, status) "
                        + "VALUES (2, 2, 10, 8, 7, 1, 1, ?, 1)",
                "{\"script\":{\"fileId\":\"101\"}}");
        insertTaskResource(101L, 8L);

        authRequest(token).queryParam("fieldKey", "script")
                .delete("/orgadmin/files/tasks/8/attachments/101").then().statusCode(200)
                .body("code", equalTo(ResultCode.OPERATION_FAIL.getCode()));
        assertThat(jdbcTemplate.queryForObject("SELECT process_status FROM resource WHERE id = 101", Integer.class))
                .isEqualTo(FileProcessStatus.Activated.getCode());
    }

    @Test
    void shouldFailDiscardWithoutFieldKey() {
        String token = admin();
        authRequest(token).delete("/orgadmin/files/tasks/8/attachments/101").then().statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    @Test
    void shouldPageTypesAtTheRoot() {
        String token = admin();
        for (int index = 1; index <= 51; index++) {
            jdbcTemplate.update(
                    "INSERT INTO project_type (id, org_id, name, priority, status, creator_id) VALUES (?, 1, ?, 0, 1, 1)",
                    index, String.format("%03d", index));
        }

        authRequest(token).queryParam("pageNum", 2).get("/orgadmin/files").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(51))
                .body("data.entries", hasSize(1))
                .body("data.entries[0].name", equalTo("051"));
    }

    @Test
    void shouldReturnEmptyRootWhenOrganizationHasNoTypes() {
        String token = admin();
        authRequest(token).get("/orgadmin/files").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(0))
                .body("data.entries", hasSize(0))
                .body("data.projectId", nullValue());
    }

    @Test
    void shouldFindBrowsableProjectsAcrossTypesAndPageInStableOrder() {
        String token = admin();
        jdbcTemplate.update("""
                INSERT INTO project_type (id, org_id, name, status, creator_id, created_at, deleted_at) VALUES
                (7, 1, '漫画', 1, 1, '2025-01-01', NULL), (8, 1, '动画', 0, 1, '2025-02-01', NULL),
                (9, 2, '外组织', 1, 1, NOW(), NULL), (10, 1, '已删除', 1, 1, NOW(), NOW())
                """);
        jdbcTemplate.update("""
                INSERT INTO project (id, org_id, type_id, title, creator_id, created_at) VALUES
                (1, 1, 7, 'A魔女', 1, '2025-01-01'), (2, 1, 8, 'A魔女', 1, '2025-03-01'),
                (3, 1, 7, 'B漫畫!_%', 1, '2025-02-01'), (4, 2, 9, '魔女', 1, NOW()),
                (5, 1, 9, '魔女', 1, NOW()), (6, 1, 10, '魔女', 1, NOW()),
                (7, 1, 7, '魔女', 1, NOW()), (8, 1, 11, '魔女', 1, NOW())
                """);
        jdbcTemplate.update("UPDATE project SET deleted_at=NOW() WHERE id=7");
        jdbcTemplate.update("UPDATE project SET status=3, resource_status=0 WHERE id=2");

        jdbcTemplate.update("""
                INSERT INTO item (id, project_id, title, task_template_id, creator_id, created_at, deleted_at) VALUES
                (11, 1, '第一话', 1, 1, '2025-02-01', NULL), (12, 1, '第二话', 1, 1, '2025-01-01', NULL),
                (21, 2, '第一章', 1, 1, '2025-03-01', NULL), (31, 3, '已删除', 1, 1, NOW(), NOW())
                """);
        jdbcTemplate.update("""
                INSERT INTO task_submission
                    (id, project_id, item_id, task_instance_id, item_task_node_id, submitter_id, created_at, deleted_at)
                VALUES (1, 1, 11, 101, 101, 1, '2025-04-01', NULL),
                       (2, 1, 12, 102, 102, 1, '2025-06-01', NULL),
                       (3, 2, 21, 103, 103, 1, '2025-05-01', NULL),
                       (4, 2, 21, 104, 104, 1, '2025-07-01', NOW()),
                       (5, 3, 31, 105, 105, 1, '2025-08-01', NULL)
                """);
        authRequest(token).get("/orgadmin/files/projects").then().statusCode(200)
                .body("data.total", equalTo(3)).body("data.list.projectId", equalTo(List.of("1", "2", "3")))
                .body("data.list[0].sortTime", equalTo("2025-06-01 00:00:00"))
                .body("data.list[2].sortTime", nullValue());
        authRequest(token).queryParam("sortBy", "RECENT_SUBMISSION").queryParam("orderDir", "ASC")
                .get("/orgadmin/files/projects").then().body("data.list.projectId", equalTo(List.of("2", "1", "3")))
                .body("data.list[0].sortTime", equalTo("2025-05-01 00:00:00"));
        authRequest(token).queryParam("keyword", " 魔女 ").queryParam("pageNum", 2).queryParam("pageSize", 1)
                .get("/orgadmin/files/projects").then().statusCode(200)
                .body("data.total", equalTo(2)).body("data.list", hasSize(1))
                .body("data.list[0].projectId", equalTo("2")).body("data.list[0].projectTitle", equalTo("A魔女"))
                .body("data.list[0].typeId", equalTo("8")).body("data.list[0].typeName", equalTo("动画"));
        authRequest(token).queryParam("sortBy", "CREATED_AT").queryParam("orderDir", "DESC")
                .get("/orgadmin/files/projects").then().body("data.list.projectId", equalTo(List.of("2", "3", "1")))
                .body("data.list[0].sortTime", equalTo("2025-03-01 00:00:00"));
        authRequest(token).queryParam("sortBy", "CREATED_AT").queryParam("orderDir", "ASC")
                .get("/orgadmin/files/projects").then().body("data.list.projectId", equalTo(List.of("1", "3", "2")));
        authRequest(token).queryParam("sortBy", "NAME").queryParam("orderDir", "ASC")
                .get("/orgadmin/files/projects").then().body("data.list.projectId", equalTo(List.of("1", "2", "3")))
                .body("data.list[0].sortTime", nullValue());
        authRequest(token).queryParam("sortBy", "NAME").queryParam("orderDir", "DESC")
                .get("/orgadmin/files/projects").then().body("data.list.projectId", equalTo(List.of("3", "1", "2")));
        authRequest(token).queryParam("sortBy", "NAME").queryParam("orderDir", "ASC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("8", "7")));
        authRequest(token).queryParam("sortBy", "NAME").queryParam("orderDir", "DESC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("7", "8")));
        authRequest(token).queryParam("typeId", 7).queryParam("sortBy", "NAME").queryParam("orderDir", "ASC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("1", "3")));
        authRequest(token).queryParam("typeId", 7).queryParam("sortBy", "NAME").queryParam("orderDir", "DESC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("3", "1")));
        authRequest(token).queryParam("typeId", 7).queryParam("projectId", 1)
                .queryParam("sortBy", "NAME").queryParam("orderDir", "ASC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("12", "11")));
        authRequest(token).queryParam("typeId", 7).queryParam("projectId", 1)
                .queryParam("sortBy", "NAME").queryParam("orderDir", "DESC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("11", "12")));
        authRequest(token).queryParam("sortBy", "CREATED_AT").queryParam("orderDir", "DESC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("8", "7")));
        authRequest(token).queryParam("sortBy", "CREATED_AT").queryParam("orderDir", "ASC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("7", "8")));
        authRequest(token).queryParam("typeId", 7).queryParam("sortBy", "CREATED_AT").queryParam("orderDir", "DESC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("3", "1")));
        authRequest(token).queryParam("typeId", 7).queryParam("sortBy", "CREATED_AT").queryParam("orderDir", "ASC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("1", "3")));
        authRequest(token).queryParam("typeId", 7).queryParam("projectId", 1)
                .queryParam("sortBy", "CREATED_AT").queryParam("orderDir", "DESC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("11", "12")));
        authRequest(token).queryParam("typeId", 7).queryParam("projectId", 1)
                .queryParam("sortBy", "CREATED_AT").queryParam("orderDir", "ASC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("12", "11")));
        authRequest(token).queryParam("keyword", "!_%").get("/orgadmin/files/projects").then()
                .body("data.total", equalTo(1)).body("data.list[0].projectId", equalTo("3"));
        authRequest(token).queryParam("keyword", "漫画").get("/orgadmin/files/projects").then()
                .body("data.total", equalTo(1)).body("data.list[0].projectId", equalTo("3"));
    }

    @Test
    void shouldSortTaskFoldersFilesAndSameSecondCreationsConsistently() {
        String token = admin();
        jdbcTemplate.update(
                "INSERT INTO project_type (id, org_id, name, status, creator_id, created_at) VALUES (7, 1, '漫画', 1, 1, '2025-01-01 00:00:00')");
        jdbcTemplate.update("""
                INSERT INTO project (id, org_id, type_id, title, creator_id, created_at) VALUES
                (10, 1, 7, 'B同秒', 1, '2025-05-01 10:00:00'),
                (11, 1, 7, 'A同秒', 1, '2025-05-01 10:00:00')
                """);
        jdbcTemplate.update("""
                INSERT INTO item (id, project_id, title, sort, task_template_id, creator_id, created_at) VALUES
                (20, 10, '第一话', 1, 1, 1, '2025-05-01 10:00:00')
                """);
        String multiFileSchema = "[{\"key\":\"script\",\"label\":\"译稿\",\"type\":\"file\",\"required\":true,\"options\":[]},"
                + "{\"key\":\"extra\",\"label\":\"对照\",\"type\":\"file\",\"required\":false,\"options\":[]}]";
        jdbcTemplate.update("""
                INSERT INTO item_task_node
                    (id, item_task_flow_id, item_id, project_id, base_task_id, name, meta_schema, sort, parallel_sort, created_at)
                VALUES
                    (30, 1, 20, 10, 1, 'Beta翻译', ?, 1, 1, '2025-05-01 09:00:00'),
                    (31, 1, 20, 10, 2, 'Alpha校对', ?, 2, 1, '2025-05-02 09:00:00')
                """, multiFileSchema, multiFileSchema);
        jdbcTemplate.update("""
                INSERT INTO task_instance (id, project_id, item_id, item_task_node_id, task_flow_id, assignee_id, status)
                VALUES (40, 10, 20, 30, 1, 1, 3), (41, 10, 20, 31, 1, 1, 3)
                """);
        jdbcTemplate.update("""
                INSERT INTO task_submission
                    (id, project_id, item_id, task_instance_id, item_task_node_id, submitter_id, version_no, metadata, status, created_at)
                VALUES
                    (50, 10, 20, 40, 30, 1, 1, '{"script":{"fileId":"201"}}', 1, '2025-05-03 12:00:00'),
                    (51, 10, 20, 40, 30, 1, 2, '{"script":{"fileId":"202"},"extra":{"fileId":"203"}}', 1, '2025-05-03 12:00:00'),
                    (52, 10, 20, 41, 31, 1, 1, '{"script":{"fileId":"204"}}', 1, '2025-05-03 12:00:00')
                """);
        insertTaskResource(201L, 40L);
        insertTaskResource(202L, 40L);
        insertTaskResource(203L, 40L);
        insertTaskResource(204L, 41L);

        // 同秒创建时间：DESC 按 id DESC，ASC 按 id ASC；NAME 省略 orderDir 默认 ASC
        authRequest(token).queryParam("sortBy", "CREATED_AT").queryParam("orderDir", "DESC")
                .get("/orgadmin/files/projects").then().statusCode(200)
                .body("data.list.projectId", equalTo(List.of("11", "10")));
        authRequest(token).queryParam("sortBy", "CREATED_AT").queryParam("orderDir", "ASC")
                .get("/orgadmin/files/projects").then().statusCode(200)
                .body("data.list.projectId", equalTo(List.of("10", "11")));
        authRequest(token).queryParam("sortBy", "NAME")
                .get("/orgadmin/files/projects").then().statusCode(200)
                .body("data.list.projectId", equalTo(List.of("11", "10")));

        // 任务文件夹排序（NAME & CREATED_AT）
        authRequest(token).queryParam("typeId", 7).queryParam("projectId", 10).queryParam("view", "task")
                .queryParam("sortBy", "NAME").queryParam("orderDir", "ASC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("2", "1")));
        authRequest(token).queryParam("typeId", 7).queryParam("projectId", 10).queryParam("view", "task")
                .queryParam("sortBy", "CREATED_AT").queryParam("orderDir", "DESC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("2", "1")));
        authRequest(token).queryParam("typeId", 7).queryParam("projectId", 10).queryParam("view", "task")
                .queryParam("sortBy", "CREATED_AT").queryParam("orderDir", "ASC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("1", "2")));

        // 文件层（itemId & taskId）按提交时间排序，保留单次提交内 meta_schema 字段顺序（202 在 203 前）
        authRequest(token).queryParam("typeId", 7).queryParam("projectId", 10).queryParam("itemId", 20)
                .queryParam("sortBy", "RECENT_SUBMISSION").queryParam("orderDir", "DESC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.fileId", equalTo(List.of("204", "202", "203", "201")));
        authRequest(token).queryParam("typeId", 7).queryParam("projectId", 10).queryParam("itemId", 20)
                .queryParam("sortBy", "RECENT_SUBMISSION").queryParam("orderDir", "ASC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.fileId", equalTo(List.of("201", "202", "203", "204")));
        authRequest(token).queryParam("typeId", 7).queryParam("projectId", 10)
                .queryParam("view", "task").queryParam("taskId", 1)
                .queryParam("sortBy", "RECENT_SUBMISSION").queryParam("orderDir", "DESC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.fileId", equalTo(List.of("202", "203", "201")));
    }

    @Test
    void shouldSortChineseNamesByPinyinAcrossLookupAndBrowseLevels() {
        String token = admin();
        jdbcTemplate.update(
                "INSERT INTO project_type (id, org_id, name, status, creator_id) VALUES (7, 1, '漫画', 1, 1)");
        jdbcTemplate.update("""
                INSERT INTO project (id, org_id, type_id, title, creator_id) VALUES
                (1, 1, 7, '黑山羊', 1),
                (2, 1, 7, '这份恋爱', 1),
                (3, 1, 7, '傲娇主人', 1),
                (4, 1, 7, '百合合租屋', 1),
                (5, 1, 7, 'HAPPY百合时光', 1)
                """);
        jdbcTemplate.update("""
                INSERT INTO item (id, project_id, title, sort, task_template_id, creator_id) VALUES
                (101, 1, '第10话', 1, 1, 1),
                (102, 1, '第2话', 2, 1, 1),
                (103, 1, '第1话', 3, 1, 1)
                """);

        authRequest(token).queryParam("typeId", 7)
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("5", "3", "4", "1", "2")));
        authRequest(token).queryParam("typeId", 7).queryParam("sortBy", "NAME").queryParam("orderDir", "DESC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("2", "1", "4", "3", "5")));
        authRequest(token).queryParam("typeId", 7).queryParam("projectId", 1)
                .queryParam("sortBy", "NAME").queryParam("orderDir", "ASC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("103", "102", "101")));
        authRequest(token).queryParam("typeId", 7).queryParam("projectId", 1)
                .queryParam("sortBy", "NAME").queryParam("orderDir", "DESC")
                .get("/orgadmin/files").then().statusCode(200)
                .body("data.entries.id", equalTo(List.of("101", "102", "103")));
        authRequest(token).queryParam("sortBy", "NAME").queryParam("orderDir", "DESC")
                .get("/orgadmin/files/projects").then().statusCode(200)
                .body("data.list.projectId", equalTo(List.of("2", "1", "4", "3", "5")));
        authRequest(token).queryParam("sortBy", "NAME").queryParam("orderDir", "DESC")
                .queryParam("pageNum", 2).queryParam("pageSize", 2)
                .get("/orgadmin/files/projects").then().statusCode(200)
                .body("data.total", equalTo(5))
                .body("data.list.projectId", equalTo(List.of("4", "3")));
        authRequest(token).queryParam("sortBy", "NAME").queryParam("orderDir", "ASC")
                .get("/orgadmin/files/projects").then().statusCode(200)
                .body("data.list.projectId", equalTo(List.of("5", "3", "4", "1", "2")));
    }

    @Test
    void shouldRequireFilesPermissionIndependentlyOfProjectManagement() {
        createUserWithOrganization(1L, "regular", "123456", "regular@example.com", 1L, 1L, "ORG_USER");
        jdbcTemplate.update("INSERT INTO org_role (id, org_id, name) VALUES (21, 1, '文件管理员')");
        jdbcTemplate.update("INSERT INTO org_member_role (id, org_id, member_id, role_id) VALUES (22, 1, 1, 21)");
        jdbcTemplate.update("INSERT INTO org_role_permission (id, org_id, role_id, permission_code) VALUES (23, 1, 21, 'org:files')");
        String token = loginAs("regular", "123456");
        authRequest(token).get("/orgadmin/files/projects").then().body("code", equalTo(ResultCode.SUCCESS.getCode()));
        jdbcTemplate.update("UPDATE org_role_permission SET permission_code='org:projects' WHERE id=23");
        authRequest(token).get("/orgadmin/files/projects").then()
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
    }

    @Test
    void shouldValidateProjectLookupFilters() {
        String token = admin();
        authRequest(token).queryParam("sortBy", "INVALID").get("/orgadmin/files/projects").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
        authRequest(token).queryParam("pageSize", 101).get("/orgadmin/files/projects").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
        authRequest(token).queryParam("keyword", "白".repeat(101)).get("/orgadmin/files/projects").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
        authRequest(token).queryParam("pageNum", "").get("/orgadmin/files/projects").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
        authRequest(token).queryParam("pageSize", "").get("/orgadmin/files/projects").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
        authRequest(token).queryParam("pageNum", "").queryParam("pageSize", "").get("/orgadmin/files/projects").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
        authRequest(token).queryParam("sortBy", "").get("/orgadmin/files/projects").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
        authRequest(token).queryParam("orderDir", "").get("/orgadmin/files/projects").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
        authRequest(token).queryParam("sortBy", "INVALID").get("/orgadmin/files").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
        authRequest(token).queryParam("orderDir", "INVALID").get("/orgadmin/files").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    private String admin() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        return loginAs("orgadmin", "123456");
    }

    private void insertProject(long id, long orgId, String title) {
        jdbcTemplate.update(
                "INSERT INTO project (id, org_id, type_id, title, creator_id) VALUES (?, ?, 0, ?, 1)",
                id, orgId, title);
    }

    private void insertNodeAndTask() {
        jdbcTemplate.update(
                "INSERT INTO item_task_node (id, item_task_flow_id, item_id, project_id, base_task_id, name, meta_schema, sort, parallel_sort) "
                        + "VALUES (7, 1, 10, 2, 1, '翻译', ?, 1, 1)",
                SCHEMA);
        jdbcTemplate.update(
                "INSERT INTO task_instance (id, project_id, item_id, item_task_node_id, task_flow_id, assignee_id, status) "
                        + "VALUES (8, 2, 10, 7, 1, 1, 3)");
    }

    private void insertTaskResource(long id, long taskId) {
        jdbcTemplate.update(
                "INSERT INTO resource (id, org_id, storage_type, storage_key, file_name, file_ext, file_size, file_mime, biz_type, biz_id, process_status, creator_id) "
                        + "VALUES (?, 1, 3, ?, ?, 'pdf', 2048, 'application/pdf', 'task_submit', ?, ?, 1)",
                id, "task_submit/" + id + ".pdf", "成果" + id + ".pdf", taskId, FileProcessStatus.Activated.getCode());
    }
}
