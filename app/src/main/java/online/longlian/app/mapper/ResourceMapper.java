package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.pojo.bo.common.ResourceUsageSummaryBO;
import online.longlian.app.pojo.entity.Resource;
import online.longlian.common.enumeration.FileProcessStatus;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/**
 * <p>
 * 通用文件存储表 Mapper 接口
 * </p>
 *
 * @author longlian
 */
@Mapper
public interface ResourceMapper extends BaseMapper<Resource> {

    /**
     * 按组织、业务类型和存储状态汇总。Wrapper 无法表达这组分状态条件聚合。
     */
    @Select("""
            <script>
            SELECT org_id AS orgId,
                   biz_type AS bizType,
                   CASE
                     WHEN storage_cleaned_at IS NOT NULL THEN 'recycled'
                     WHEN process_status = 1 THEN 'active'
                     WHEN process_status = 2 AND biz_id != 0 THEN 'retention'
                     ELSE 'unbound'
                   END AS state,
                   COUNT(*) AS fileCount,
                   CAST(COALESCE(SUM(file_size), 0) AS SIGNED) AS bytes
            FROM resource
            WHERE deleted_at IS NULL
              AND biz_type IN ('cover', 'thumbnail', 'task_submit')
              AND org_id IN
              <foreach collection="orgIds" item="orgId" open="(" separator="," close=")">#{orgId}</foreach>
            GROUP BY org_id, biz_type, state
            </script>
            """)
    List<ResourceUsageSummaryBO> summarizeUsage(@Param("orgIds") List<Long> orgIds);

    /**
     * 按企划主键批量反查封面/缩略图是否仍在引用，判断和更新在同一条语句里完成。
     */
    @Update("""
            <script>
            UPDATE resource
            SET process_status = #{deprecatedStatus},
                deprecated_at = #{executeTime},
                updated_at = #{executeTime}
            WHERE id IN
              <foreach collection="resourceIds" item="id" open="(" separator="," close=")">#{id}</foreach>
              AND deleted_at IS NULL
              AND process_status = #{activatedStatus}
              AND storage_cleaned_at IS NULL
              AND NOT EXISTS (
                  SELECT 1 FROM project
                  WHERE project.id = resource.biz_id
                    AND project.deleted_at IS NULL
                    AND (project.cover_file_id = resource.id OR project.thumbnail_file_id = resource.id)
              )
            </script>
            """)
    int deprecateUnreferencedProjectMedia(@Param("resourceIds") List<Long> resourceIds,
                                          @Param("executeTime") LocalDateTime executeTime,
                                          @Param("activatedStatus") int activatedStatus,
                                          @Param("deprecatedStatus") int deprecatedStatus);

    /**
     * 用户与组织头像共用 avatar 业务类型，按双主键批量反查是否仍在引用。
     */
    @Update("""
            <script>
            UPDATE resource
            SET process_status = #{deprecatedStatus},
                deprecated_at = #{executeTime},
                updated_at = #{executeTime}
            WHERE id IN
              <foreach collection="resourceIds" item="id" open="(" separator="," close=")">#{id}</foreach>
              AND deleted_at IS NULL
              AND process_status = #{activatedStatus}
              AND storage_cleaned_at IS NULL
              AND NOT EXISTS (
                  SELECT 1 FROM `user`
                  WHERE `user`.id = resource.biz_id
                    AND `user`.deleted_at IS NULL
                    AND `user`.avatar_file_id = resource.id
              )
              AND NOT EXISTS (
                  SELECT 1 FROM organization
                  WHERE organization.id = resource.biz_id
                    AND organization.deleted_at IS NULL
                    AND organization.avatar_file_id = resource.id
              )
            </script>
            """)
    int deprecateUnreferencedAvatar(@Param("resourceIds") List<Long> resourceIds,
                                    @Param("executeTime") LocalDateTime executeTime,
                                    @Param("activatedStatus") int activatedStatus,
                                    @Param("deprecatedStatus") int deprecatedStatus);

    /**
     * 命中 project_attachment 唯一索引 (project_id, file_id) 批量反查企划附件引用。
     */
    @Update("""
            <script>
            UPDATE resource
            SET process_status = #{deprecatedStatus},
                deprecated_at = #{executeTime},
                updated_at = #{executeTime}
            WHERE id IN
              <foreach collection="resourceIds" item="id" open="(" separator="," close=")">#{id}</foreach>
              AND deleted_at IS NULL
              AND process_status = #{activatedStatus}
              AND storage_cleaned_at IS NULL
              AND NOT EXISTS (
                  SELECT 1 FROM project_attachment
                  WHERE project_attachment.project_id = resource.biz_id
                    AND project_attachment.file_id = resource.id
                    AND project_attachment.deleted_at IS NULL
              )
            </script>
            """)
    int deprecateUnreferencedProjectAttachment(@Param("resourceIds") List<Long> resourceIds,
                                               @Param("executeTime") LocalDateTime executeTime,
                                               @Param("activatedStatus") int activatedStatus,
                                               @Param("deprecatedStatus") int deprecatedStatus);

    /**
     * 按站点主键批量反查自定义站点图标是否仍在引用。
     */
    @Update("""
            <script>
            UPDATE resource
            SET process_status = #{deprecatedStatus},
                deprecated_at = #{executeTime},
                updated_at = #{executeTime}
            WHERE id IN
              <foreach collection="resourceIds" item="id" open="(" separator="," close=")">#{id}</foreach>
              AND deleted_at IS NULL
              AND process_status = #{activatedStatus}
              AND storage_cleaned_at IS NULL
              AND NOT EXISTS (
                  SELECT 1 FROM organization_site
                  WHERE organization_site.id = resource.biz_id
                    AND organization_site.deleted_at IS NULL
                    AND organization_site.icon_file_id = resource.id
              )
            </script>
            """)
    int deprecateUnreferencedSiteIcon(@Param("resourceIds") List<Long> resourceIds,
                                      @Param("executeTime") LocalDateTime executeTime,
                                      @Param("activatedStatus") int activatedStatus,
                                      @Param("deprecatedStatus") int deprecatedStatus);

    /**
     * 按任务实例主键与 (task_instance_id, version_no) 索引范围批量反查任务提交及暂存 JSON 中的 fileId 引用。
     * LIKE 带上结束引号，避免 12 命中 123。
     */
    @Update("""
            <script>
            UPDATE resource
            SET process_status = #{deprecatedStatus},
                deprecated_at = #{executeTime},
                updated_at = #{executeTime}
            WHERE id IN
              <foreach collection="resourceIds" item="id" open="(" separator="," close=")">#{id}</foreach>
              AND deleted_at IS NULL
              AND process_status = #{activatedStatus}
              AND storage_cleaned_at IS NULL
              AND NOT EXISTS (
                  SELECT 1 FROM task_submission submission
                  INNER JOIN task_instance instance
                      ON instance.id = submission.task_instance_id AND instance.deleted_at IS NULL
                  WHERE submission.task_instance_id = resource.biz_id
                    AND submission.deleted_at IS NULL
                    AND submission.metadata LIKE CONCAT('%"fileId":"', resource.id, '"%')
              )
              AND NOT EXISTS (
                  SELECT 1 FROM task_instance draft_instance
                  WHERE draft_instance.id = resource.biz_id
                    AND draft_instance.deleted_at IS NULL
                    AND draft_instance.draft_metadata LIKE CONCAT('%"fileId":"', resource.id, '"%')
              )
            </script>
            """)
    int deprecateUnreferencedTaskSubmit(@Param("resourceIds") List<Long> resourceIds,
                                        @Param("executeTime") LocalDateTime executeTime,
                                        @Param("activatedStatus") int activatedStatus,
                                        @Param("deprecatedStatus") int deprecatedStatus);

    /**
     * 组织文件页主动弃置任务提交文件。提交内容和暂存仍可能引用它，那些页面会显示为不可用。
     * 封面、头像和企划附件仍引用时不弃置，避免误伤其他资料。
     */
    @Update("""
            UPDATE resource
            SET process_status = #{deprecatedStatus},
                deprecated_at = #{executeTime},
                updated_at = #{executeTime}
            WHERE id = #{resourceId}
              AND org_id = #{orgId}
              AND biz_type = 'task_submit'
              AND biz_id = #{taskInstanceId}
              AND deleted_at IS NULL
              AND process_status = #{activatedStatus}
              AND storage_cleaned_at IS NULL
              AND NOT EXISTS (
                  SELECT 1 FROM project
                  WHERE deleted_at IS NULL
                    AND (cover_file_id = #{resourceId} OR thumbnail_file_id = #{resourceId})
              )
              AND NOT EXISTS (
                  SELECT 1 FROM `user`
                  WHERE deleted_at IS NULL AND avatar_file_id = #{resourceId}
              )
              AND NOT EXISTS (
                  SELECT 1 FROM organization
                  WHERE deleted_at IS NULL AND avatar_file_id = #{resourceId}
              )
              AND NOT EXISTS (
                  SELECT 1 FROM project_attachment
                  WHERE deleted_at IS NULL AND file_id = #{resourceId}
              )
              AND NOT EXISTS (
                  SELECT 1 FROM organization_site
                  WHERE deleted_at IS NULL AND icon_file_id = #{resourceId}
              )
            """)
    int deprecateTaskSubmitFile(@Param("resourceId") Long resourceId,
                                @Param("taskInstanceId") Long taskInstanceId,
                                @Param("orgId") Long orgId,
                                @Param("executeTime") LocalDateTime executeTime,
                                @Param("activatedStatus") int activatedStatus,
                                @Param("deprecatedStatus") int deprecatedStatus);

    default int markUploadedIfPending(Long id, Long orgId, Long creatorId, LocalDateTime now) {
        return update(null, new LambdaUpdateWrapper<Resource>()
                .eq(Resource::getId, id)
                .eq(orgId != null, Resource::getOrgId, orgId)
                .eq(Resource::getCreatorId, creatorId)
                .eq(Resource::getBizId, 0L)
                .eq(Resource::getProcessStatus, FileProcessStatus.Pending)
                .set(Resource::getProcessStatus, FileProcessStatus.Uploaded)
                .set(Resource::getUpdatedAt, now));
    }

    default int markAbortedIfPending(Long id, Long orgId, Long creatorId, LocalDateTime now) {
        return update(null, new LambdaUpdateWrapper<Resource>()
                .eq(Resource::getId, id)
                .eq(orgId != null, Resource::getOrgId, orgId)
                .eq(Resource::getCreatorId, creatorId)
                .eq(Resource::getBizId, 0L)
                .eq(Resource::getProcessStatus, FileProcessStatus.Pending)
                .set(Resource::getProcessStatus, FileProcessStatus.Deprecated)
                .set(Resource::getDeprecatedAt, now)
                .set(Resource::getStorageCleanedAt, now)
                .set(Resource::getUpdatedAt, now));
    }
}
