package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.pojo.entity.OrgMemberRole;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

@Mapper
public interface OrgMemberRoleMapper extends BaseMapper<OrgMemberRole> {

    record RoleMemberCount(Long roleId, Long memberCount) {
    }

    default List<OrgMemberRole> listByMemberId(Long memberId) {
        return selectList(new LambdaQueryWrapper<OrgMemberRole>()
                .eq(OrgMemberRole::getMemberId, memberId));
    }

    default List<OrgMemberRole> listByMemberIds(Collection<Long> memberIds) {
        if (memberIds == null || memberIds.isEmpty()) {
            return List.of();
        }
        return selectList(new LambdaQueryWrapper<OrgMemberRole>()
                .in(OrgMemberRole::getMemberId, memberIds));
    }

    default int deleteByMemberId(Long memberId) {
        return delete(new LambdaQueryWrapper<OrgMemberRole>()
                .eq(OrgMemberRole::getMemberId, memberId));
    }

    default int deleteByRoleId(Long roleId) {
        return delete(new LambdaQueryWrapper<OrgMemberRole>()
                .eq(OrgMemberRole::getRoleId, roleId));
    }

    List<RoleMemberCount> countActiveMembersByRoleIds(@Param("orgId") Long orgId,
                                                      @Param("roleIds") Collection<Long> roleIds);

    long countActiveRolesForMember(@Param("orgId") Long orgId, @Param("memberId") Long memberId);

    List<String> selectEnabledPermissionCodesByMemberId(@Param("orgId") Long orgId,
                                                        @Param("memberId") Long memberId);

    long countMatchingEnabledPermissionsForMember(@Param("orgId") Long orgId,
                                                  @Param("memberId") Long memberId,
                                                  @Param("codes") Collection<String> codes);

    List<Long> selectEnabledMemberUserIdsByPermissionCode(@Param("orgId") Long orgId,
                                                          @Param("code") String code);
}
