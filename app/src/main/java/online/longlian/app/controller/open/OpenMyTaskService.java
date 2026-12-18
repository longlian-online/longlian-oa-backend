package online.longlian.app.controller.open;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.util.OpenCursorCodec;
import online.longlian.app.common.util.OpenQuerySupport;
import online.longlian.app.pojo.bo.open.OpenCursorBO;
import online.longlian.app.pojo.bo.workflow.mytask.MyTaskKeysetItemBO;
import online.longlian.app.pojo.bo.workflow.mytask.MyTaskKeysetParamsBO;
import online.longlian.app.pojo.bo.workflow.mytask.MyTaskKeysetResultBO;
import online.longlian.app.pojo.dto.open.OpenMyTaskListDTO;
import online.longlian.app.pojo.vo.open.OpenMyTaskVO;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import online.longlian.app.usecase.mytask.MyTaskService;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * 开放面我的待办查询。
 * 跨模块只读（standard #9）：开放面是跨领域的查询域，键集游标在本域编码，
 * 待办口径（CLAIMED、可提交/等前置分组、按接取时间排序）全部走我的待办域 {@link MyTaskService}。
 */
@Service
@RequiredArgsConstructor
public class OpenMyTaskService {

    /** 业务时钟与库内时间一致，游标毫秒值按此时区换算。 */
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private final MyTaskService myTaskService;

    public OpenPageVO<OpenMyTaskVO> listMyTasks(Long userId, Long orgId, OpenMyTaskListDTO dto) {
        OpenCursorBO cursor = OpenQuerySupport.parseCursor(dto.getCursor());
        int limit = OpenQuerySupport.resolveLimit(dto.getLimit());
        if (cursor != null && cursor.afterUpdatedAtMillis() == null) {
            // 交叉端点的游标缺少时间分量，按参数错误拒绝
            throw new AppException(ResultCode.PARAM_ERROR, "游标格式错误");
        }
        LocalDateTime afterClaimedAt = cursor == null ? null : toDateTime(cursor.afterUpdatedAtMillis());
        Long afterInstanceId = cursor == null ? null : cursor.afterId();
        MyTaskKeysetResultBO page = myTaskService.listMyTasksKeyset(new MyTaskKeysetParamsBO(
                userId, orgId, dto.getBucket(), dto.getProjectId(), dto.getBaseTaskId(),
                afterClaimedAt, afterInstanceId, limit));
        List<OpenMyTaskVO> items = page.list().stream().map(this::toVO).toList();
        if (!page.hasMore() || page.lastInstanceId() == null) {
            return new OpenPageVO<>(items, null, false);
        }
        String nextCursor = OpenCursorCodec.encode(new OpenCursorBO(
                page.lastInstanceId(), toMillis(page.lastClaimedAt())));
        return new OpenPageVO<>(items, nextCursor, true);
    }

    private OpenMyTaskVO toVO(MyTaskKeysetItemBO item) {
        OpenMyTaskVO vo = new OpenMyTaskVO();
        vo.setTaskInstanceId(item.instanceId());
        vo.setNodeName(item.nodeName());
        vo.setBaseTaskId(item.baseTaskId());
        vo.setItemId(item.itemId());
        vo.setItemTitle(item.itemTitle());
        vo.setProjectId(item.projectId());
        vo.setProjectName(item.projectName());
        vo.setTaskStatus(item.taskStatus());
        vo.setRevision(item.revision());
        vo.setClaimedAt(item.claimedAt());
        vo.setBucket(item.bucket());
        vo.setRejected(item.rejected());
        vo.setStageSort(item.stageSort());
        vo.setSlotIndex(item.slotIndex());
        vo.setSlotTotal(item.slotTotal());
        vo.setSerialStep(item.serialStep());
        vo.setWaitingStageName(item.waitingStageName());
        vo.setWaitingSlotIndex(item.waitingSlotIndex());
        vo.setWaitingSlotTotal(item.waitingSlotTotal());
        vo.setWaitingSerialStep(item.waitingSerialStep());
        return vo;
    }

    private LocalDateTime toDateTime(Long epochMillis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), BUSINESS_ZONE);
    }

    private long toMillis(LocalDateTime time) {
        return time.atZone(BUSINESS_ZONE).toInstant().toEpochMilli();
    }
}
