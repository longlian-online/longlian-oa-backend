package online.longlian.app.usecase.workshop;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import online.longlian.app.common.enumeration.WorkshopSortBy;
import online.longlian.app.pojo.bo.project.workshop.WorkshopListParamsBO;
import online.longlian.app.pojo.entity.Project;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WorkshopQueryBuilderTest {

    private final WorkshopQueryBuilder queryBuilder = new WorkshopQueryBuilder();

    @BeforeEach
    void initTableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Project.class);
    }

    @Test
    void buildWorkshopProjectQuery_supportsAllSortOrdersAndFilters() {
        LambdaQueryWrapper<Project> defaultSort = queryBuilder.buildWorkshopProjectQuery(
                WorkshopListParamsBO.builder().orgId(1L).userId(2L).keyword(" 企划 ").isMyCreated(true).build(), 3L);
        assertThat(defaultSort.getCustomSqlSegment()).contains("FROM task_submission s").contains("leader_id");

        LambdaQueryWrapper<Project> createdAsc = queryBuilder.buildWorkshopProjectQuery(
                WorkshopListParamsBO.builder().orgId(1L).userId(2L).sortBy(WorkshopSortBy.CREATED_ASC).build(), null);
        assertThat(createdAsc.getCustomSqlSegment()).contains("created_at ASC");

        LambdaQueryWrapper<Project> createdDesc = queryBuilder.buildWorkshopProjectQuery(
                WorkshopListParamsBO.builder().orgId(1L).userId(2L).sortBy(WorkshopSortBy.CREATED_DESC).build(), null);
        assertThat(createdDesc.getCustomSqlSegment()).contains("created_at DESC");
    }
}
