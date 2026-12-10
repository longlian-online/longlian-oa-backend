package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.pojo.entity.ProjectWorkshop;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * <p>
 * 企划-工坊关联表（用户添加企划） Mapper 接口
 * </p>
 *
 * @author longlian
 * @since 2026-03-17
 */
@Mapper
public interface ProjectWorkshopMapper extends BaseMapper<ProjectWorkshop> {

    /**
     * 需联表 project 校验 org_id 与软删除，LambdaQueryWrapper 无法表达跨表过滤。
     */
    @Select("""
            SELECT DISTINCT pw.user_id
            FROM project_workshop pw
            INNER JOIN project p ON p.id = pw.project_id AND p.deleted_at IS NULL
            WHERE pw.deleted_at IS NULL
              AND pw.project_id = #{projectId}
              AND p.org_id = #{orgId}
            """)
    List<Long> selectJoinedUserIdsInOrgProject(@Param("orgId") Long orgId,
                                               @Param("projectId") Long projectId);
}
