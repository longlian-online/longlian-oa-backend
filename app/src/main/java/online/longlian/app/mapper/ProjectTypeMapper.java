package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.pojo.entity.ProjectType;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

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

    default Page<ProjectType> selectOrgFileCreatedPage(Page<ProjectType> page, Long orgId, SortDirection orderDir) {
        boolean asc = orderDir == SortDirection.ASC;
        return selectPage(page, new LambdaQueryWrapper<ProjectType>()
                .select(ProjectType::getId, ProjectType::getName)
                .eq(ProjectType::getOrgId, orgId)
                .orderBy(true, asc, ProjectType::getCreatedAt)
                .orderBy(true, asc, ProjectType::getId));
    }

    default List<ProjectType> selectOrgFileNameList(Long orgId) {
        return selectList(new LambdaQueryWrapper<ProjectType>()
                .select(ProjectType::getId, ProjectType::getName, ProjectType::getPriority)
                .eq(ProjectType::getOrgId, orgId));
    }
}
