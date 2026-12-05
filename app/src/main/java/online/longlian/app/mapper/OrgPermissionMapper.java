package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.pojo.entity.OrgPermission;
import online.longlian.common.enumeration.Status;
import org.apache.ibatis.annotations.Mapper;
import org.springframework.util.StringUtils;

import java.util.Collection;
import java.util.List;

@Mapper
public interface OrgPermissionMapper extends BaseMapper<OrgPermission> {

    default OrgPermission findByCode(String code) {
        return selectOne(new LambdaQueryWrapper<OrgPermission>()
                .eq(OrgPermission::getCode, code));
    }

    default List<OrgPermission> listOrdered(String keyword, String groupName, Status status) {
        LambdaQueryWrapper<OrgPermission> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String trimmed = keyword.trim();
            wrapper.and(w -> w.like(OrgPermission::getCode, trimmed)
                    .or()
                    .like(OrgPermission::getName, trimmed));
        }
        if (StringUtils.hasText(groupName)) {
            wrapper.eq(OrgPermission::getGroupName, groupName.trim());
        }
        if (status != null) {
            wrapper.eq(OrgPermission::getStatus, status);
        }
        wrapper.orderByAsc(OrgPermission::getSortOrder, OrgPermission::getId);
        return selectList(wrapper);
    }

    default List<OrgPermission> listEnabledOrdered() {
        return selectList(new LambdaQueryWrapper<OrgPermission>()
                .eq(OrgPermission::getStatus, Status.ENABLED)
                .orderByAsc(OrgPermission::getSortOrder, OrgPermission::getId));
    }

    default List<OrgPermission> listEnabledByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return selectList(new LambdaQueryWrapper<OrgPermission>()
                .in(OrgPermission::getId, ids)
                .eq(OrgPermission::getStatus, Status.ENABLED)
                .orderByAsc(OrgPermission::getSortOrder, OrgPermission::getId));
    }

    default List<String> listEnabledCodes() {
        return selectList(new LambdaQueryWrapper<OrgPermission>()
                .select(OrgPermission::getCode)
                .eq(OrgPermission::getStatus, Status.ENABLED)
                .orderByAsc(OrgPermission::getSortOrder, OrgPermission::getId))
                .stream()
                .map(OrgPermission::getCode)
                .toList();
    }

    default boolean existsEnabledByCodes(Collection<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return false;
        }
        return selectCount(new LambdaQueryWrapper<OrgPermission>()
                .in(OrgPermission::getCode, codes)
                .eq(OrgPermission::getStatus, Status.ENABLED)) > 0;
    }
}
