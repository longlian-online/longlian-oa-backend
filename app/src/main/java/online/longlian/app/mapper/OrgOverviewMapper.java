package online.longlian.app.mapper;

import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.ActiveFlowNodeRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.BaseTaskOptionRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.CompletedTaskRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.EnabledMemberRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.ItemPeriodRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.ItemStageCompletedTimeBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.OptionRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.UserFixedCountRowBO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 组织协作概况只读聚合查询 Mapper。
 * 涉及多表关联统计与按阶段快照拉取，LambdaQueryWrapper 无法清晰表达，统一维护在同名 XML 中。
 */
@Mapper
public interface OrgOverviewMapper {

    List<ItemPeriodRowBO> selectItemsInPeriod(@Param("orgId") Long orgId,
                                              @Param("typeId") Long typeId,
                                              @Param("start") LocalDateTime start,
                                              @Param("endExcl") LocalDateTime endExcl);

    List<CompletedTaskRowBO> selectCompletedTasksInPeriod(@Param("orgId") Long orgId,
                                                          @Param("typeId") Long typeId,
                                                          @Param("start") LocalDateTime start,
                                                          @Param("endExcl") LocalDateTime endExcl);

    List<Long> selectRejectedInstanceIds(@Param("instanceIds") List<Long> instanceIds);

    List<ItemStageCompletedTimeBO> selectItemStageCompletedTimes(@Param("itemIds") List<Long> itemIds);

    List<ActiveFlowNodeRowBO> selectActiveFlowNodes(@Param("orgId") Long orgId,
                                                    @Param("typeId") Long typeId);

    List<UserFixedCountRowBO> selectFixedAssignmentCountsByUser(@Param("orgId") Long orgId,
                                                                @Param("typeId") Long typeId);

    List<EnabledMemberRowBO> selectEnabledOrgMembers(@Param("orgId") Long orgId);

    List<OptionRowBO> selectOrgProjectTypeOptions(@Param("orgId") Long orgId);

    List<BaseTaskOptionRowBO> selectEnabledBaseTasks(@Param("orgId") Long orgId);
}
