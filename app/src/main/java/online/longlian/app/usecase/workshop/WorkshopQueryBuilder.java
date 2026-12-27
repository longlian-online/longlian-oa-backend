package online.longlian.app.usecase.workshop;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.enumeration.WorkshopSortBy;
import online.longlian.app.pojo.bo.project.workshop.WorkshopListParamsBO;
import online.longlian.app.pojo.entity.Project;
import online.longlian.common.enumeration.Status;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
@RequiredArgsConstructor
class WorkshopQueryBuilder {

    public LambdaQueryWrapper<Project> buildWorkshopProjectQuery(WorkshopListParamsBO params, Long typeId) {
        LambdaQueryWrapper<Project> wrapper = new LambdaQueryWrapper<Project>()
                .eq(Project::getOrgId, params.getOrgId())
                .eq(Project::getResourceStatus, Status.ENABLED)
                .exists("""
                        SELECT 1 FROM project_workshop pw
                        WHERE pw.project_id = project.id AND pw.user_id = {0} AND pw.deleted_at IS NULL
                        """, params.getUserId());
        if (StringUtils.hasText(params.getKeyword())) {
            wrapper.like(Project::getTitle, params.getKeyword().trim());
        }
        if (typeId != null) {
            wrapper.eq(Project::getTypeId, typeId);
        }
        if (Boolean.TRUE.equals(params.getIsMyCreated())) {
            wrapper.and(w -> w.eq(Project::getLeaderId, params.getUserId())
                    .or()
                    .exists("""
                            SELECT 1 FROM project_maintainer pm
                            WHERE pm.project_id = project.id AND pm.user_id = {0}
                            """, params.getUserId()));
        }
        if (params.getSortBy() == WorkshopSortBy.CREATED_ASC) {
            wrapper.orderByAsc(Project::getCreatedAt, Project::getId);
        } else if (params.getSortBy() == WorkshopSortBy.CREATED_DESC) {
            wrapper.orderByDesc(Project::getCreatedAt, Project::getId);
        } else {
            // 提交时间是聚合值而非实体字段；固定 SQL 不接受任何用户输入。
            wrapper.last("""
                    ORDER BY (
                        SELECT MAX(s.created_at) FROM task_submission s
                        WHERE s.project_id = project.id AND s.deleted_at IS NULL
                    ) DESC, project.created_at DESC, project.id DESC
                    """);
        }
        return wrapper;
    }
}
