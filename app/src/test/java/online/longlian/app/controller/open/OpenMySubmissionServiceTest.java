package online.longlian.app.controller.open;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.util.OpenCursorCodec;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.pojo.bo.open.OpenCursorBO;
import online.longlian.app.pojo.bo.workflow.mytask.MySubmissionRowBO;
import online.longlian.app.pojo.bo.workflow.mytask.MySubmissionSearchParamsBO;
import online.longlian.app.pojo.dto.open.OpenMySubmissionListDTO;
import online.longlian.app.pojo.vo.open.OpenMySubmissionVO;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OpenMySubmissionServiceTest {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    @Mock
    private TaskSubmissionMapper taskSubmissionMapper;

    private OpenMySubmissionService service;

    @BeforeEach
    void setUp() {
        service = new OpenMySubmissionService(taskSubmissionMapper);
    }

    @Test
    void shouldListMySubmissionsWithKeysetCursorAndKeywordEscape() {
        LocalDateTime cursorTime = LocalDateTime.of(2026, 3, 1, 10, 0, 0);
        LocalDateTime t1 = LocalDateTime.of(2026, 3, 2, 12, 0, 0);
        LocalDateTime t2 = LocalDateTime.of(2026, 3, 3, 12, 0, 0);

        MySubmissionRowBO row1 = new MySubmissionRowBO();
        row1.setInstanceId(101L);
        row1.setItemId(201L);
        row1.setProjectId(301L);
        row1.setProjectName("企划A");
        row1.setItemTitle("第1话");
        row1.setNodeName("翻译");
        row1.setLatestSubmittedAt(t1);
        row1.setSubmissionCount(2);
        row1.setLatestVersionNo(3);

        MySubmissionRowBO row2 = new MySubmissionRowBO();
        row2.setInstanceId(102L);
        row2.setItemId(202L);
        row2.setProjectId(301L);
        row2.setProjectName("企划A");
        row2.setItemTitle("第2话");
        row2.setNodeName("校对");
        row2.setLatestSubmittedAt(t2);
        row2.setSubmissionCount(null);
        row2.setLatestVersionNo(null);

        when(taskSubmissionMapper.selectMySubmissionsKeyset(
                any(MySubmissionSearchParamsBO.class), any(), any(), any(), eq(2)))
                .thenReturn(List.of(row1, row2));

        OpenMySubmissionListDTO dto = new OpenMySubmissionListDTO();
        dto.setKeyword("100%_!测试");
        dto.setLimit(1);
        dto.setUpdatedSince("2026-03-01 00:00:00");
        dto.setCursor(OpenCursorCodec.encode(new OpenCursorBO(
                99L, cursorTime.atZone(BUSINESS_ZONE).toInstant().toEpochMilli())));

        OpenPageVO<OpenMySubmissionVO> page = service.listMySubmissions(10L, 20L, dto);

        ArgumentCaptor<MySubmissionSearchParamsBO> paramsCaptor = ArgumentCaptor.forClass(MySubmissionSearchParamsBO.class);
        verify(taskSubmissionMapper).selectMySubmissionsKeyset(
                paramsCaptor.capture(),
                eq(LocalDateTime.of(2026, 3, 1, 0, 0, 0)),
                eq(cursorTime),
                eq(99L),
                eq(2));
        assertThat(paramsCaptor.getValue().getMatchPattern()).isEqualTo("%100!%!_!!测试%");

        assertThat(page.isHasMore()).isTrue();
        assertThat(page.getList()).hasSize(1);
        OpenMySubmissionVO first = page.getList().getFirst();
        assertThat(first.getTaskInstanceId()).isEqualTo(101L);
        assertThat(first.getSubmissionCount()).isEqualTo(2);
        assertThat(first.getLatestVersionNo()).isEqualTo(3);

        OpenCursorBO decoded = OpenCursorCodec.decode(page.getNextCursor());
        assertThat(decoded.afterId()).isEqualTo(101L);
        assertThat(decoded.afterUpdatedAtMillis())
                .isEqualTo(t1.atZone(BUSINESS_ZONE).toInstant().toEpochMilli());
    }

    @Test
    void shouldReturnEmptyPageAndRejectCursorWithoutTimestamp() {
        when(taskSubmissionMapper.selectMySubmissionsKeyset(any(), any(), any(), any(), eq(51)))
                .thenReturn(List.of());

        OpenPageVO<OpenMySubmissionVO> empty = service.listMySubmissions(10L, 20L, new OpenMySubmissionListDTO());
        assertThat(empty.getList()).isEmpty();
        assertThat(empty.isHasMore()).isFalse();
        assertThat(empty.getNextCursor()).isNull();

        OpenMySubmissionListDTO badDto = new OpenMySubmissionListDTO();
        badDto.setCursor(OpenCursorCodec.encode(new OpenCursorBO(1L, null)));
        assertThatThrownBy(() -> service.listMySubmissions(10L, 20L, badDto))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());
    }
}
