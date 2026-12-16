package online.longlian.app.service.project;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import online.longlian.app.common.enumeration.BaseTaskSortBy;
import online.longlian.app.common.enumeration.SortByTime;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.common.enumeration.TaskTemplateSortBy;
import online.longlian.app.pojo.bo.project.ProjectListParamsBO;
import online.longlian.app.pojo.bo.project.admin.ProjectAdminListParamsBO;
import online.longlian.app.pojo.bo.workflow.basetask.BaseTaskListParamsBO;
import online.longlian.app.pojo.bo.workflow.template.TaskTemplateListParamsBO;
import online.longlian.app.pojo.dto.app.ProjectListDTO;
import online.longlian.app.pojo.entity.BaseTask;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.TaskTemplate;
import online.longlian.app.service.project.admin.OrgAdminProjectQueryBuilder;
import online.longlian.app.service.workflow.basetask.BaseTaskQueryBuilder;
import online.longlian.app.service.workflow.template.TaskTemplateQueryBuilder;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProjectQueryBuilderTest {

    @BeforeEach
    void initTableInfo() {
        var cfg = new MybatisConfiguration();
        var assistant = new MapperBuilderAssistant(cfg, "");
        TableInfoHelper.initTableInfo(assistant, Project.class);
        TableInfoHelper.initTableInfo(assistant, BaseTask.class);
        TableInfoHelper.initTableInfo(assistant, TaskTemplate.class);
    }

    @Test
    void shouldBuildSortQueriesAcrossProjectBaseTaskAndTemplateBuilders() {
        ProjectQueryBuilder pqb = new ProjectQueryBuilder();
        var updateAsc = pqb.buildListQuery(ProjectListParamsBO.builder()
                .orgId(1L).sortByTime(SortByTime.UPDATE).orderDir(SortDirection.ASC).build(), null);
        assertThat(updateAsc.getCustomSqlSegment()).contains("FROM item i").contains("IS NULL ASC");

        var updateDesc = pqb.buildListQuery(ProjectListParamsBO.builder()
                .orgId(1L).sortByTime(SortByTime.UPDATE).orderDir(SortDirection.DESC).build(), null);
        assertThat(updateDesc.getCustomSqlSegment()).contains("FROM item i").contains("DESC, project.created_at DESC, project.id DESC");

        var recentSubmission = pqb.buildListQuery(ProjectListParamsBO.builder()
                .orgId(1L).sortByTime(SortByTime.RECENT_SUBMISSION).orderDir(SortDirection.DESC).build(), null);
        assertThat(recentSubmission.getCustomSqlSegment()).contains("FROM task_submission s").contains("DESC, project.created_at DESC, project.id DESC");

        var createAsc = pqb.buildListQuery(ProjectListParamsBO.builder()
                .orgId(1L).sortByTime(SortByTime.CREATE).orderDir(SortDirection.ASC).build(), null);
        assertThat(createAsc.getCustomSqlSegment()).contains("ORDER BY").contains("created_at ASC").contains("id ASC");

        var createDesc = pqb.buildListQuery(ProjectListParamsBO.builder()
                .orgId(1L).sortByTime(SortByTime.CREATE).orderDir(SortDirection.DESC).build(), null);
        assertThat(createDesc.getCustomSqlSegment()).contains("ORDER BY").contains("created_at DESC").contains("id DESC");

        OrgAdminProjectQueryBuilder oqb = new OrgAdminProjectQueryBuilder();
        assertThat(oqb.buildAdminListQuery(ProjectAdminListParamsBO.builder()
                .orgId(1L).orderDir(SortDirection.ASC).build())).isNotNull();

        String rawMeta = "{\"other\":\"x\"}";
        assertThat(ProjectSearchSupport.prioritizeMetadata(rawMeta, "[\"$.tags[0]\"]")).isEqualTo(rawMeta);

        BaseTaskQueryBuilder bqb = new BaseTaskQueryBuilder();
        assertThat(bqb.buildListQuery(BaseTaskListParamsBO.builder()
                .orgId(1L).sortBy(BaseTaskSortBy.CREATED_AT).orderDir(SortDirection.ASC).build())).isNotNull();

        TaskTemplateQueryBuilder tqb = new TaskTemplateQueryBuilder();
        var templateQuery = tqb.buildListQuery(TaskTemplateListParamsBO.builder()
                .orgId(1L).sortBy(TaskTemplateSortBy.CREATED_AT).orderDir(SortDirection.ASC).build());
        assertThat(templateQuery.getCustomSqlSegment()).contains("scope =");

        ProjectListDTO left = new ProjectListDTO();
        ProjectListDTO right = new ProjectListDTO();
        assertThat(left).isEqualTo(right).isNotEqualTo(new Object());
    }
}
