package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.pojo.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.springframework.util.StringUtils;

/**
 * <p>
 * 系统用户表 Mapper 接口
 * </p>
 *
 * @author longlian
 * @since 2026-02-04
 */
@Mapper
public interface UserMapper extends BaseMapper<User> {

    default Page<User> selectPageForAdminSecurity(Page<User> page, String keyword) {
        LambdaQueryWrapper<User> wrapper = new LambdaQueryWrapper<User>()
                .select(User::getId, User::getUsername, User::getNickname, User::getEmail, User::getStatus, User::getCreatedAt)
                .orderByDesc(User::getCreatedAt)
                .orderByDesc(User::getId);
        if (StringUtils.hasText(keyword)) {
            String trimmed = keyword.trim();
            wrapper.and(q -> q.like(User::getUsername, trimmed)
                    .or().like(User::getNickname, trimmed)
                    .or().like(User::getEmail, trimmed));
        }
        return selectPage(page, wrapper);
    }

    /**
     * 写入整个 config JSON 列，LambdaQueryWrapper 无法表达 JSON_EXTRACT。
     */
    @Update("""
            UPDATE `user`
            SET config = JSON_EXTRACT(#{config}, '$')
            WHERE id = #{userId} AND deleted_at IS NULL
            """)
    int replaceConfig(@Param("userId") Long userId, @Param("config") String config);

    /**
     * JSON_MERGE_PATCH 在数据库内合并本次字段；null 删除对应字段，未出现的字段保持原值。
     * 字段级合并无法用 LambdaQueryWrapper 表达。
     */
    @Update("""
            UPDATE `user`
            SET config = JSON_MERGE_PATCH(config, JSON_EXTRACT(#{config}, '$'))
            WHERE id = #{userId} AND deleted_at IS NULL
            """)
    int patchConfig(@Param("userId") Long userId, @Param("config") String config);
}
