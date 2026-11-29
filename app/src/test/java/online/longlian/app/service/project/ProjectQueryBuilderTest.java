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
        assertThat(pqb.buildListQuery(ProjectListParamsBO.builder()
                .orgId(1L).sortByTime(SortByTime.UPDATE).orderDir(SortDirection.ASC).build(), null)).isNotNull();
        assertThat(pqb.buildListQuery(ProjectListParamsBO.builder()
                .orgId(1L).sortByTime(SortByTime.UPDATE).orderDir(SortDirection.DESC).build(), null)).isNotNull();
        assertThat(pqb.buildListQuery(ProjectListParamsBO.builder()
                .orgId(1L).sortByTime(SortByTime.CREATE).orderDir(SortDirection.ASC).build(), null)).isNotNull();

        OrgAdminProjectQueryBuilder oqb = new OrgAdminProjectQueryBuilder();
        assertThat(oqb.buildAdminListQuery(ProjectAdminListParamsBO.builder()
                .orgId(1L).orderDir(SortDirection.ASC).build())).isNotNull();

        String rawMeta = "{\"other\":\"x\"}";
        assertThat(ProjectSearchSupport.prioritizeMetadata(rawMeta, "[\"$.tags[0]\"]")).isEqualTo(rawMeta);

        BaseTaskQueryBuilder bqb = new BaseTaskQueryBuilder();
        assertThat(bqb.buildListQuery(BaseTaskListParamsBO.builder()
                .orgId(1L).sortBy(BaseTaskSortBy.CREATED_AT).orderDir(SortDirection.ASC).build())).isNotNull();

        TaskTemplateQueryBuilder tqb = new TaskTemplateQueryBuilder();
        assertThat(tqb.buildListQuery(TaskTemplateListParamsBO.builder()
                .orgId(1L).sortBy(TaskTemplateSortBy.CREATED_AT).orderDir(SortDirection.ASC).build())).isNotNull();
    }
}
