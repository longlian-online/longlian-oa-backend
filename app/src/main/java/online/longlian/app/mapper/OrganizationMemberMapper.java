package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.common.constants.InviteConstants;
import online.longlian.app.pojo.entity.OrganizationMember;
import online.longlian.common.enumeration.Status;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * <p>
 * 组织成员表 Mapper 接口
 * </p>
 *
 * @author longlian
 * @since
 */
@Mapper
public interface OrganizationMemberMapper extends BaseMapper<OrganizationMember> {

    default int updateStaffName(Long memberId, String staffName, LocalDateTime updatedAt) {
        return update(null, new LambdaUpdateWrapper<OrganizationMember>()
                .eq(OrganizationMember::getId, memberId)
                .set(OrganizationMember::getStaffName, staffName)
                .set(OrganizationMember::getUpdatedAt, updatedAt));
    }

    default List<OrganizationMember> selectStaffNamesByOrgIdAndUserIds(Long orgId, Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyList();
        }
        return selectList(new LambdaQueryWrapper<OrganizationMember>()
                .select(OrganizationMember::getUserId, OrganizationMember::getStaffName)
                .eq(OrganizationMember::getOrgId, orgId)
                .in(OrganizationMember::getUserId, userIds));
    }

    default OrganizationMember findEnabledByUserIdAndOrgId(Long userId, Long orgId) {
        return selectOne(new LambdaQueryWrapper<OrganizationMember>()
                .eq(OrganizationMember::getUserId, userId)
                .eq(OrganizationMember::getOrgId, orgId)
                .eq(OrganizationMember::getStatus, Status.ENABLED));
    }

    default Set<Long> findEnabledUserIdsInOrg(Long orgId, Collection<Long> userIds) {
        return selectList(new LambdaQueryWrapper<OrganizationMember>()
                        .select(OrganizationMember::getUserId)
                        .eq(OrganizationMember::getOrgId, orgId)
                        .eq(OrganizationMember::getStatus, Status.ENABLED)
                        .in(OrganizationMember::getUserId, userIds))
                .stream()
                .map(OrganizationMember::getUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    default List<Long> listEnabledOwnerUserIds(Long orgId) {
        return selectList(new LambdaQueryWrapper<OrganizationMember>()
                        .select(OrganizationMember::getUserId)
                        .eq(OrganizationMember::getOrgId, orgId)
                        .eq(OrganizationMember::getStatus, Status.ENABLED)
                        .eq(OrganizationMember::getOrgRole, InviteConstants.ROLE_ORG_OWNER))
                .stream()
                .map(OrganizationMember::getUserId)
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
    }
}
