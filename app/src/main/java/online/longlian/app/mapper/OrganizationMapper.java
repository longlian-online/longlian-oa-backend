package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.pojo.entity.Organization;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;

/**
 * <p>
 * 组织表 Mapper 接口
 * </p>
 *
 * @author longlian
 * @since 2026-03-17
 */
@Mapper
public interface OrganizationMapper extends BaseMapper<Organization> {

    default boolean isSiteNavigationEnabled(Long orgId) {
        Organization organization = selectOne(new LambdaQueryWrapper<Organization>()
                .select(Organization::getId, Organization::getSiteNavigationEnabled)
                .eq(Organization::getId, orgId));
        return organization == null || !Boolean.FALSE.equals(organization.getSiteNavigationEnabled());
    }

    default void updateSiteNavigationEnabled(Long orgId, boolean enabled, LocalDateTime updatedAt) {
        update(null, new LambdaUpdateWrapper<Organization>()
                .eq(Organization::getId, orgId)
                .set(Organization::getSiteNavigationEnabled, enabled)
                .set(Organization::getUpdatedAt, updatedAt));
    }
}
