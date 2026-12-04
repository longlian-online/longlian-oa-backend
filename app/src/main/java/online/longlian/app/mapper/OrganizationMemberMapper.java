package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.pojo.entity.OrganizationMember;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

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

    default OrganizationMember selectByOrgIdAndUserId(Long orgId, Long userId) {
        return selectOne(new LambdaQueryWrapper<OrganizationMember>()
                .eq(OrganizationMember::getOrgId, orgId)
                .eq(OrganizationMember::getUserId, userId)
                .last("LIMIT 1"));
    }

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
}
