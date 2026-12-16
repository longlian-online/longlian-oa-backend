package online.longlian.app.controller.open;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.util.OpenCursorCodec;
import online.longlian.app.common.util.OpenQuerySupport;
import online.longlian.app.pojo.bo.open.OpenCursorBO;
import online.longlian.app.pojo.bo.workflow.plaza.PlazaProjectGroupResultBO;
import online.longlian.app.pojo.bo.workflow.plaza.PlazaTaskResultBO;
import online.longlian.app.pojo.bo.workflow.plaza.TaskPlazaKeysetParamsBO;
import online.longlian.app.pojo.bo.workflow.plaza.TaskPlazaKeysetResultBO;
import online.longlian.app.pojo.dto.open.OpenTaskPlazaListDTO;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import online.longlian.app.pojo.vo.open.OpenPlazaProjectGroupVO;
import online.longlian.app.pojo.vo.open.OpenPlazaTaskVO;
import online.longlian.app.usecase.taskplaza.TaskPlazaService;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * 开放面任务广场查询。
 * 跨模块只读（standard #9）：开放面是跨领域的查询域，键集游标在本域编码；
 * 缺人口径与装配（阶段推导、槽位统计）全部走任务广场域 {@link TaskPlazaService}。
 */
@Service
@RequiredArgsConstructor
public class OpenTaskPlazaService {

    /** 业务时钟与库内时间一致，游标毫秒值按此时区换算。 */
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private final TaskPlazaService taskPlazaService;

    public OpenPageVO<OpenPlazaProjectGroupVO> getTaskPlaza(Long orgId, OpenTaskPlazaListDTO dto) {
        OpenCursorBO cursor = OpenQuerySupport.parseCursor(dto.getCursor());
        int limit = OpenQuerySupport.resolveLimit(dto.getLimit());
        if (cursor != null && cursor.afterUpdatedAtMillis() == null) {
            // 交叉端点的游标缺少时间分量，按参数错误拒绝
            throw new AppException(ResultCode.PARAM_ERROR, "游标格式错误");
        }
        LocalDateTime afterUpdatedAt = cursor == null ? null : toDateTime(cursor.afterUpdatedAtMillis());
        Long afterProjectId = cursor == null ? null : cursor.afterId();
        TaskPlazaKeysetResultBO page = taskPlazaService.getTaskPlazaKeyset(new TaskPlazaKeysetParamsBO(
                orgId, dto.getBaseTaskId(), dto.getTypeId(), dto.getKeyword(), dto.getStageScope(),
                afterUpdatedAt, afterProjectId, limit));
        List<OpenPlazaProjectGroupVO> groups = page.groups().stream().map(this::toGroupVO).toList();
        if (!page.hasMore() || page.lastProjectId() == null) {
            return new OpenPageVO<>(groups, null, false);
        }
        String nextCursor = OpenCursorCodec.encode(new OpenCursorBO(
                page.lastProjectId(), toMillis(page.lastProjectUpdatedAt())));
        return new OpenPageVO<>(groups, nextCursor, true);
    }

    private OpenPlazaProjectGroupVO toGroupVO(PlazaProjectGroupResultBO bo) {
        OpenPlazaProjectGroupVO vo = new OpenPlazaProjectGroupVO();
        vo.setProjectId(bo.getProjectId());
        vo.setTitle(bo.getTitle());
        vo.setTypeId(bo.getTypeId());
        vo.setTypeName(bo.getTypeName());
        vo.setCoverUrl(bo.getCoverUrl());
        vo.setThumbnailUrl(bo.getThumbnailUrl());
        vo.setPendingCount(bo.getPendingCount());
        vo.setItemCount(bo.getItemCount());
        vo.setTasks(bo.getTasks() == null ? List.of()
                : bo.getTasks().stream().map(this::toTaskVO).toList());
        return vo;
    }

    private OpenPlazaTaskVO toTaskVO(PlazaTaskResultBO bo) {
        OpenPlazaTaskVO vo = new OpenPlazaTaskVO();
        vo.setInstanceId(bo.getInstanceId());
        vo.setItemId(bo.getItemId());
        vo.setItemTitle(bo.getItemTitle());
        vo.setNodeName(bo.getNodeName());
        vo.setBaseTaskId(bo.getBaseTaskId());
        vo.setRevision(bo.getRevision());
        vo.setStageIndex(bo.getStageIndex());
        vo.setStageTotal(bo.getStageTotal());
        vo.setParallelTotal(bo.getParallelTotal());
        vo.setFilledSlots(bo.getFilledSlots());
        vo.setPendingSlots(bo.getPendingSlots());
        vo.setSlotIndex(bo.getSlotIndex());
        vo.setSlotTotal(bo.getSlotTotal());
        vo.setSerialStep(bo.getSerialStep());
        vo.setCreatedAt(bo.getCreatedAt());
        vo.setIsCurrentStage(bo.getIsCurrentStage());
        return vo;
    }

    private LocalDateTime toDateTime(Long epochMillis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), BUSINESS_ZONE);
    }

    private long toMillis(LocalDateTime time) {
        return time.atZone(BUSINESS_ZONE).toInstant().toEpochMilli();
    }
}
