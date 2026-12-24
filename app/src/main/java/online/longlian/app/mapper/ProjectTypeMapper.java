package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.common.enumeration.OrgFileSort;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.pojo.entity.ProjectType;
import org.apache.ibatis.annotations.Mapper;

/**
 * <p>
 * 企划类型表 Mapper 接口
 * </p>
 *
 * @author longlian
 * @since 2026-03-17
 */
@Mapper
public interface ProjectTypeMapper extends BaseMapper<ProjectType> {

    default Page<ProjectType> selectOrgFilePage(Page<ProjectType> page, Long orgId,
                                                OrgFileSort sortBy, SortDirection orderDir) {
        LambdaQueryWrapper<ProjectType> query = new LambdaQueryWrapper<ProjectType>()
                .eq(ProjectType::getOrgId, orgId);
        if (sortBy == OrgFileSort.NAME) {
            query.orderBy(true, orderDir != SortDirection.DESC, ProjectType::getName)
                    .orderByAsc(ProjectType::getId);
        } else if (sortBy == OrgFileSort.CREATED_AT) {
            boolean asc = orderDir == SortDirection.ASC;
            query.orderBy(true, asc, ProjectType::getCreatedAt)
                    .orderBy(true, asc, ProjectType::getId);
        } else {
            query.orderByDesc(ProjectType::getPriority)
                    .orderByAsc(ProjectType::getName)
                    .orderByAsc(ProjectType::getId);
        }
        return selectPage(page, query);
    }
}
