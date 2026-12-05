package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.pojo.entity.OrgRole;
import org.apache.ibatis.annotations.Mapper;

import java.util.Collection;
import java.util.List;

@Mapper
public interface OrgRoleMapper extends BaseMapper<OrgRole> {

    default List<OrgRole> listByOrgId(Long orgId) {
        return selectList(new LambdaQueryWrapper<OrgRole>()
                .eq(OrgRole::getOrgId, orgId)
                .orderByAsc(OrgRole::getCreatedAt, OrgRole::getId));
    }

    default OrgRole findByOrgIdAndId(Long orgId, Long roleId) {
        return selectOne(new LambdaQueryWrapper<OrgRole>()
                .eq(OrgRole::getOrgId, orgId)
                .eq(OrgRole::getId, roleId));
    }

    default OrgRole findByOrgIdAndName(Long orgId, String name) {
        return selectOne(new LambdaQueryWrapper<OrgRole>()
                .eq(OrgRole::getOrgId, orgId)
                .eq(OrgRole::getName, name));
    }

    default List<OrgRole> listByOrgIdAndIds(Long orgId, Collection<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return List.of();
        }
        return selectList(new LambdaQueryWrapper<OrgRole>()
                .eq(OrgRole::getOrgId, orgId)
                .in(OrgRole::getId, roleIds)
                .orderByAsc(OrgRole::getCreatedAt, OrgRole::getId));
    }
}
