package online.longlian.app.controller.open;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.util.OpenCursorCodec;
import online.longlian.app.common.util.OpenQuerySupport;
import online.longlian.app.pojo.bo.open.OpenCursorBO;
import online.longlian.app.pojo.bo.workflow.item.ItemKeysetListParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemKeysetListResultBO;
import online.longlian.app.pojo.bo.workflow.item.ProjectItemListResultBO;
import online.longlian.app.pojo.bo.workflow.item.ProjectItemNodeResultBO;
import online.longlian.app.pojo.dto.open.OpenProjectItemListDTO;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import online.longlian.app.pojo.vo.open.OpenProjectItemNodeVO;
import online.longlian.app.pojo.vo.open.OpenProjectItemVO;
import online.longlian.app.service.workflow.item.ItemService;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * 开放面企划下项目查询。
 * 跨模块只读（standard #9）：开放面是跨领域的查询域，键集游标与增量过滤在本域组装，
 * 项目口径（可见性、进度、当前节点、提交记录标记）全部走项目域 {@link ItemService}，本域不写业务表。
 * 键集分页无法用 Page 插件表达，取 limit+1 判定 hasMore。
 */
@Service
@RequiredArgsConstructor
public class OpenProjectItemService {

    /** 业务时钟与库内时间一致，游标毫秒值按此时区换算。 */
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private final ItemService itemService;

    public OpenPageVO<OpenProjectItemVO> listProjectItems(
            Long projectId, Long orgId, OpenProjectItemListDTO dto) {
        OpenCursorBO cursor = OpenQuerySupport.parseCursor(dto.getCursor());
        LocalDateTime updatedSince = OpenQuerySupport.parseUpdatedSince(dto.getUpdatedSince());
        int limit = OpenQuerySupport.resolveLimit(dto.getLimit());
        if (cursor != null && cursor.afterUpdatedAtMillis() == null) {
            // 交叉端点的游标缺少时间分量，按参数错误拒绝
            throw new AppException(ResultCode.PARAM_ERROR, "游标格式错误");
        }
        LocalDateTime afterUpdatedAt = cursor == null ? null : toDateTime(cursor.afterUpdatedAtMillis());
        Long afterId = cursor == null ? null : cursor.afterId();
        ItemKeysetListResultBO page = itemService.listProjectItemsKeyset(new ItemKeysetListParamsBO(
                projectId, orgId, dto.getKeyword(), dto.getStatus(), afterUpdatedAt, afterId, updatedSince, limit));
        List<OpenProjectItemVO> items = page.list().stream()
                .map(this::toVO)
                .toList();
        if (!page.hasMore() || page.lastId() == null) {
            return new OpenPageVO<>(items, null, false);
        }
        String nextCursor = OpenCursorCodec.encode(
                new OpenCursorBO(page.lastId(), toMillis(page.lastUpdatedAt())));
        return new OpenPageVO<>(items, nextCursor, true);
    }

    private OpenProjectItemVO toVO(ProjectItemListResultBO row) {
        OpenProjectItemVO vo = new OpenProjectItemVO();
        vo.setId(row.getId());
        vo.setTitle(row.getTitle());
        vo.setStatus(row.getStatus());
        vo.setCurrentNodeName(row.getCurrentNodeName());
        vo.setProgressPercent(row.getProgressPercent());
        vo.setHasSubmissionRecord(row.getHasSubmissionRecord());
        vo.setCreatedAt(row.getCreatedAt());
        vo.setUpdatedAt(row.getUpdatedAt());
        vo.setNodes(row.getNodes() == null ? List.of()
                : row.getNodes().stream().map(this::toNodeVO).toList());
        return vo;
    }

    private OpenProjectItemNodeVO toNodeVO(ProjectItemNodeResultBO node) {
        OpenProjectItemNodeVO vo = new OpenProjectItemNodeVO();
        vo.setTaskInstanceId(node.getTaskInstanceId());
        vo.setBaseTaskId(node.getBaseTaskId());
        vo.setName(node.getName());
        vo.setSort(node.getSort());
        vo.setParallelSort(node.getParallelSort());
        vo.setTaskStatus(node.getTaskStatus());
        vo.setRevision(node.getRevision());
        return vo;
    }

    private LocalDateTime toDateTime(Long epochMillis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), BUSINESS_ZONE);
    }

    private long toMillis(LocalDateTime time) {
        return time.atZone(BUSINESS_ZONE).toInstant().toEpochMilli();
    }
}
