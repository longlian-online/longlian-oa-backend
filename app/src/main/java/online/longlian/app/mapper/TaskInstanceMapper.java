package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.pojo.bo.project.workshop.blocker.TaskInstanceLatestRejectionBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerNodeRowBO;
import online.longlian.app.pojo.bo.workflow.mytask.ClaimedTaskLoadRowBO;
import online.longlian.app.pojo.bo.workflow.task.ItemStageNodeStatusBO;
import online.longlian.app.pojo.bo.workflow.mytask.MyTaskRowBO;
import online.longlian.app.pojo.bo.workflow.plaza.PlazaProjectSummaryBO;
import online.longlian.app.pojo.bo.workflow.plaza.PlazaTaskRowBO;
import online.longlian.app.pojo.bo.workflow.plaza.TaskPlazaSearchParamsBO;
import online.longlian.app.pojo.entity.TaskInstance;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * <p>
 * 任务实例表 Mapper 接口
 * </p>
 *
 * @author longlian
 * @since 2026-03-17
 */
@Mapper
public interface TaskInstanceMapper extends BaseMapper<TaskInstance> {

    /** 任务广场：分页返回存在缺人任务的企划聚合行 */
    List<PlazaProjectSummaryBO> selectPlazaProjectSummaries(@Param("params") TaskPlazaSearchParamsBO params,
                                                            @Param("offset") int offset,
                                                            @Param("size") int size);

    /** 任务广场：符合筛选条件的缺人企划总数 */
    long selectPlazaProjectCount(@Param("params") TaskPlazaSearchParamsBO params);

    /**
     * 任务广场：指定企划匹配阶段范围内的实例行（含已占用槽位）。
     * 需要保留同阶段其他槽位再过滤任务类型，跨多表且与分页查询共用阶段关联。
     */
    List<PlazaTaskRowBO> selectPlazaTaskRows(@Param("params") TaskPlazaSearchParamsBO params,
                                             @Param("projectIds") List<Long> projectIds);

    /** 任务广场开放面：按企划 (updated_at, id) 升序的缺人企划聚合行，键集条件见 XML。 */
    List<PlazaProjectSummaryBO> selectPlazaProjectSummariesKeyset(@Param("params") TaskPlazaSearchParamsBO params,
                                                                   @Param("afterUpdatedAt") LocalDateTime afterUpdatedAt,
                                                                   @Param("afterProjectId") Long afterProjectId,
                                                                   @Param("size") int size);

    /**
     * 我的待办：当前用户在当前组织内已接取（CLAIMED）的任务，按接取时间排序。
     */
    List<MyTaskRowBO> selectMyClaimedTasks(@Param("userId") Long userId,
                                           @Param("orgId") Long orgId,
                                           @Param("desc") boolean desc);

    /**
     * 组员负载：指定成员在当前组织启用企划内已接取（CLAIMED）的任务，按接取人、接取时间升序。
     * 空的接取人列表不要调用，IN 为空会产生非法 SQL。
     */
    List<ClaimedTaskLoadRowBO> selectClaimedTasksByAssignees(
            @Param("orgId") Long orgId,
            @Param("assigneeIds") List<Long> assigneeIds);

    /** 指定项目内全部任务节点及其完成情况（前置判定用） */
    List<ItemStageNodeStatusBO> selectItemStageNodeStatuses(@Param("itemIds") List<Long> itemIds);

    default List<TaskInstance> selectByItemAndNodeIds(Long itemId, List<Long> nodeIds) {
        return selectList(new LambdaQueryWrapper<TaskInstance>()
                .eq(TaskInstance::getItemId, itemId)
                .in(TaskInstance::getItemTaskNodeId, nodeIds));
    }

    /**
     * 工坊阻塞追踪：批量拉取启用且进行中企划下进行中项目的全部任务节点实例。
     * 跨 5 张表关联，由上层按阶段推导解锁时间与阻塞起算点。
     */
    List<WorkshopBlockerNodeRowBO> selectWorkshopBlockerNodeRows(
            @Param("orgId") Long orgId,
            @Param("leaderId") Long leaderId,
            @Param("typeId") Long typeId);

    /**
     * 批量查询任务实例最近一次被打回时间（status = 2-REJECTED）。
     * 空列表不要调用。
     */
    List<TaskInstanceLatestRejectionBO> selectLatestRejectedAtByInstanceIds(
            @Param("instanceIds") List<Long> instanceIds);
}
