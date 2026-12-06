package online.longlian.app.controller.open;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.util.OpenCursorCodec;
import online.longlian.app.common.util.OpenQuerySupport;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.pojo.bo.open.OpenCursorBO;
import online.longlian.app.pojo.bo.workflow.mytask.MySubmissionRowBO;
import online.longlian.app.pojo.bo.workflow.mytask.MySubmissionSearchParamsBO;
import online.longlian.app.pojo.dto.open.OpenMySubmissionListDTO;
import online.longlian.app.pojo.vo.open.OpenMySubmissionVO;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * 开放面我的提交历史查询：按任务实例聚合当前用户在密钥组织内的提交记录，
 * 按 (latestSubmittedAt, instanceId) 升序键集翻页，支持 updatedSince 增量拉取。
 */
@Service
@RequiredArgsConstructor
public class OpenMySubmissionService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private final TaskSubmissionMapper taskSubmissionMapper;

    public OpenPageVO<OpenMySubmissionVO> listMySubmissions(
            Long userId, Long orgId, OpenMySubmissionListDTO dto) {
        int limit = OpenQuerySupport.resolveLimit(dto.getLimit());
        OpenCursorBO cursor = OpenQuerySupport.parseCursor(dto.getCursor());
        LocalDateTime updatedSince = OpenQuerySupport.parseUpdatedSince(dto.getUpdatedSince());
        if (cursor != null && cursor.afterUpdatedAtMillis() == null) {
            throw new AppException(ResultCode.PARAM_ERROR, "游标格式错误");
        }
        LocalDateTime afterSubmittedAt = cursor == null ? null : toDateTime(cursor.afterUpdatedAtMillis());
        Long afterInstanceId = cursor == null ? null : cursor.afterId();

        MySubmissionSearchParamsBO searchParams = MySubmissionSearchParamsBO.builder()
                .userId(userId)
                .orgId(orgId)
                .matchPattern(buildMatchPattern(dto.getKeyword()))
                .desc(false)
                .build();

        List<MySubmissionRowBO> rows = taskSubmissionMapper.selectMySubmissionsKeyset(
                searchParams, updatedSince, afterSubmittedAt, afterInstanceId, limit + 1);
        boolean hasMore = rows.size() > limit;
        if (hasMore) {
            rows = rows.subList(0, limit);
        }
        if (rows.isEmpty()) {
            return new OpenPageVO<>(List.of(), null, false);
        }
        List<OpenMySubmissionVO> items = rows.stream()
                .map(this::toVO)
                .toList();
        if (!hasMore) {
            return new OpenPageVO<>(items, null, false);
        }
        MySubmissionRowBO last = rows.get(rows.size() - 1);
        String nextCursor = OpenCursorCodec.encode(
                new OpenCursorBO(last.getInstanceId(), toMillis(last.getLatestSubmittedAt())));
        return new OpenPageVO<>(items, nextCursor, true);
    }

    private OpenMySubmissionVO toVO(MySubmissionRowBO row) {
        OpenMySubmissionVO vo = new OpenMySubmissionVO();
        vo.setTaskInstanceId(row.getInstanceId());
        vo.setItemId(row.getItemId());
        vo.setItemTitle(row.getItemTitle());
        vo.setProjectId(row.getProjectId());
        vo.setProjectName(row.getProjectName());
        vo.setNodeName(row.getNodeName());
        vo.setLatestSubmittedAt(row.getLatestSubmittedAt());
        vo.setSubmissionCount(row.getSubmissionCount() == null ? 0 : row.getSubmissionCount());
        vo.setLatestVersionNo(row.getLatestVersionNo() == null ? 0 : row.getLatestVersionNo());
        return vo;
    }

    private String buildMatchPattern(String keyword) {
        if (!StringUtils.hasText(keyword)) {
            return null;
        }
        return "%" + keyword.trim()
                .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }

    private LocalDateTime toDateTime(Long epochMillis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), BUSINESS_ZONE);
    }

    private long toMillis(LocalDateTime time) {
        return time.atZone(BUSINESS_ZONE).toInstant().toEpochMilli();
    }
}
