package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.pojo.entity.OrganizationSiteGroup;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface OrganizationSiteGroupMapper extends BaseMapper<OrganizationSiteGroup> {

    default List<OrganizationSiteGroup> selectByOrgId(Long orgId) {
        return selectList(new LambdaQueryWrapper<OrganizationSiteGroup>()
                .eq(OrganizationSiteGroup::getOrgId, orgId)
                .orderByDesc(OrganizationSiteGroup::getPriority)
                .orderByAsc(OrganizationSiteGroup::getId));
    }

    default boolean existsByName(Long orgId, String name, Long excludeId) {
        return selectCount(new LambdaQueryWrapper<OrganizationSiteGroup>()
                .eq(OrganizationSiteGroup::getOrgId, orgId)
                .eq(OrganizationSiteGroup::getName, name)
                .ne(excludeId != null, OrganizationSiteGroup::getId, excludeId)) > 0;
    }

    default void updateGroupFields(Long id, String name, Integer priority, LocalDateTime updatedAt) {
        update(null, new LambdaUpdateWrapper<OrganizationSiteGroup>()
                .eq(OrganizationSiteGroup::getId, id)
                .set(OrganizationSiteGroup::getName, name)
                .set(priority != null, OrganizationSiteGroup::getPriority, priority)
                .set(OrganizationSiteGroup::getUpdatedAt, updatedAt));
    }
}
