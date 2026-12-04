package online.longlian.app.service.project;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.enumeration.SortByTime;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.pojo.bo.project.ProjectListParamsBO;
import online.longlian.app.pojo.entity.Project;
import online.longlian.common.enumeration.Status;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ProjectQueryBuilder {

    public LambdaQueryWrapper<Project> buildListQuery(ProjectListParamsBO params, Long typeId) {
        LambdaQueryWrapper<Project> queryWrapper = new LambdaQueryWrapper<Project>()
                .eq(Project::getOrgId, params.getOrgId())
                .eq(Project::getResourceStatus, Status.ENABLED)
                .eq(typeId != null, Project::getTypeId, typeId);

        if (params.getSortByTime() == SortByTime.RECENT_SUBMISSION) {
            // 提交时间是聚合值而非实体字段；固定 SQL 不接受任何用户输入。
            queryWrapper.last("""
                    ORDER BY (
                        SELECT MAX(s.created_at) FROM task_submission s
                        WHERE s.project_id = project.id AND s.deleted_at IS NULL
                    ) DESC, project.created_at DESC, project.id DESC
                    """);
        } else if (params.getSortByTime() == SortByTime.UPDATE) {
            // 最近更新以最新项目创建时间为准；固定 SQL 不接受任何用户输入。
            if (params.getOrderDir() == SortDirection.ASC) {
                queryWrapper.last("""
                        ORDER BY (
                            SELECT MAX(i.created_at) FROM item i
                            WHERE i.project_id = project.id AND i.deleted_at IS NULL
                        ) IS NULL ASC, (
                            SELECT MAX(i.created_at) FROM item i
                            WHERE i.project_id = project.id AND i.deleted_at IS NULL
                        ) ASC, project.created_at ASC, project.id ASC
                        """);
            } else {
                queryWrapper.last("""
                        ORDER BY (
                            SELECT MAX(i.created_at) FROM item i
                            WHERE i.project_id = project.id AND i.deleted_at IS NULL
                        ) DESC, project.created_at DESC, project.id DESC
                        """);
            }
        } else {
            if (params.getOrderDir() == SortDirection.ASC) {
                queryWrapper.orderByAsc(Project::getCreatedAt, Project::getId);
            } else {
                queryWrapper.orderByDesc(Project::getCreatedAt, Project::getId);
            }
        }

        return queryWrapper;
    }
}
