package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.pojo.entity.OrgRolePermission;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

@Mapper
public interface OrgRolePermissionMapper extends BaseMapper<OrgRolePermission> {

    record PermissionUsageCount(Long permissionId, Long roleCount) {
    }

    default List<OrgRolePermission> listByRoleId(Long roleId) {
        return selectList(new LambdaQueryWrapper<OrgRolePermission>()
                .eq(OrgRolePermission::getRoleId, roleId));
    }

    default List<OrgRolePermission> listByRoleIds(Collection<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return List.of();
        }
        return selectList(new LambdaQueryWrapper<OrgRolePermission>()
                .in(OrgRolePermission::getRoleId, roleIds));
    }

    default int deleteByRoleId(Long roleId) {
        return delete(new LambdaQueryWrapper<OrgRolePermission>()
                .eq(OrgRolePermission::getRoleId, roleId));
    }

    long countActiveRolesByPermissionId(@Param("permissionId") Long permissionId);

    List<PermissionUsageCount> countActiveRolesByPermissionIds(@Param("permissionIds") Collection<Long> permissionIds);
}
