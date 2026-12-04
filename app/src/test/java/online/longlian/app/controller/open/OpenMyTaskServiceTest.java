package online.longlian.app.controller.open;

import online.longlian.app.common.enumeration.MyTaskBucket;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.common.util.OpenCursorCodec;
import online.longlian.app.pojo.bo.open.OpenCursorBO;
import online.longlian.app.pojo.bo.workflow.mytask.MyTaskKeysetItemBO;
import online.longlian.app.pojo.bo.workflow.mytask.MyTaskKeysetParamsBO;
import online.longlian.app.pojo.bo.workflow.mytask.MyTaskKeysetResultBO;
import online.longlian.app.pojo.dto.open.OpenMyTaskListDTO;
import online.longlian.app.pojo.vo.open.OpenMyTaskVO;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import online.longlian.app.usecase.mytask.MyTaskService;
import online.longlian.common.enumeration.TaskInstanceStatus;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OpenMyTaskServiceTest {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    @Mock
    private MyTaskService myTaskService;

    private OpenMyTaskService openMyTaskService;

    @BeforeEach
    void setUp() {
        openMyTaskService = new OpenMyTaskService(myTaskService);
    }

    @Test
    void shouldListMyTasksWithCursorAndEncodeNextCursor() {
        LocalDateTime cursorTime = LocalDateTime.of(2026, 3, 1, 10, 0, 0);
        LocalDateTime claimedAt = LocalDateTime.of(2026, 3, 2, 12, 30, 0);
        OpenMyTaskListDTO dto = new OpenMyTaskListDTO();
        dto.setBucket(MyTaskBucket.SUBMITTABLE);
        dto.setLimit(10);
        dto.setCursor(OpenCursorCodec.encode(new OpenCursorBO(
                88L, cursorTime.atZone(BUSINESS_ZONE).toInstant().toEpochMilli())));

        MyTaskKeysetItemBO item = new MyTaskKeysetItemBO(
                99L, "翻译", 20L, "第1话", 30L, "企划A",
                TaskInstanceStatus.CLAIMED, 3L, claimedAt, MyTaskBucket.SUBMITTABLE);
        when(myTaskService.listMyTasksKeyset(any(MyTaskKeysetParamsBO.class)))
                .thenReturn(new MyTaskKeysetResultBO(List.of(item), claimedAt, 99L, true));

        OpenPageVO<OpenMyTaskVO> page = openMyTaskService.listMyTasks(11L, 22L, dto);

        ArgumentCaptor<MyTaskKeysetParamsBO> captor = ArgumentCaptor.forClass(MyTaskKeysetParamsBO.class);
        verify(myTaskService).listMyTasksKeyset(captor.capture());
        MyTaskKeysetParamsBO params = captor.getValue();
        assertThat(params.userId()).isEqualTo(11L);
        assertThat(params.orgId()).isEqualTo(22L);
        assertThat(params.bucket()).isEqualTo(MyTaskBucket.SUBMITTABLE);
        assertThat(params.afterClaimedAt()).isEqualTo(cursorTime);
        assertThat(params.afterInstanceId()).isEqualTo(88L);
        assertThat(params.limit()).isEqualTo(10);

        assertThat(page.isHasMore()).isTrue();
        OpenCursorBO decodedNext = OpenCursorCodec.decode(page.getNextCursor());
        assertThat(decodedNext.afterId()).isEqualTo(99L);
        assertThat(decodedNext.afterUpdatedAtMillis())
                .isEqualTo(claimedAt.atZone(BUSINESS_ZONE).toInstant().toEpochMilli());

        assertThat(page.getList()).hasSize(1);
        OpenMyTaskVO vo = page.getList().get(0);
        assertThat(vo.getTaskInstanceId()).isEqualTo(99L);
        assertThat(vo.getNodeName()).isEqualTo("翻译");
        assertThat(vo.getItemId()).isEqualTo(20L);
        assertThat(vo.getItemTitle()).isEqualTo("第1话");
        assertThat(vo.getProjectId()).isEqualTo(30L);
        assertThat(vo.getProjectName()).isEqualTo("企划A");
        assertThat(vo.getTaskStatus()).isEqualTo(TaskInstanceStatus.CLAIMED);
        assertThat(vo.getRevision()).isEqualTo(3L);
        assertThat(vo.getClaimedAt()).isEqualTo(claimedAt);
        assertThat(vo.getBucket()).isEqualTo(MyTaskBucket.SUBMITTABLE);
    }

    @Test
    void shouldReturnNoNextCursorWhenHasMoreFalseOrLastIdMissing() {
        OpenMyTaskListDTO dto = new OpenMyTaskListDTO();
        when(myTaskService.listMyTasksKeyset(any(MyTaskKeysetParamsBO.class)))
                .thenReturn(new MyTaskKeysetResultBO(List.of(), null, null, false))
                .thenReturn(new MyTaskKeysetResultBO(List.of(), null, null, true));

        OpenPageVO<OpenMyTaskVO> page1 = openMyTaskService.listMyTasks(11L, 22L, dto);
        OpenPageVO<OpenMyTaskVO> page2 = openMyTaskService.listMyTasks(11L, 22L, dto);

        assertThat(page1.isHasMore()).isFalse();
        assertThat(page1.getNextCursor()).isNull();
        assertThat(page2.isHasMore()).isFalse();
        assertThat(page2.getNextCursor()).isNull();
    }

    @Test
    void shouldRejectCursorWithoutTimestamp() {
        OpenMyTaskListDTO dto = new OpenMyTaskListDTO();
        dto.setCursor(OpenCursorCodec.encode(new OpenCursorBO(1L, null)));

        assertThatThrownBy(() -> openMyTaskService.listMyTasks(11L, 22L, dto))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());
    }

    @Test
    void shouldDelegateThroughOpenMyTaskController() {
        OpenMyTaskController controller = new OpenMyTaskController(openMyTaskService);
        when(myTaskService.listMyTasksKeyset(any(MyTaskKeysetParamsBO.class)))
                .thenReturn(new MyTaskKeysetResultBO(List.of(), null, null, false));

        OpenPageVO<OpenMyTaskVO> page = controller.listMyTasks(
                new OpenApiPrincipal(1L, 11L, 22L), new OpenMyTaskListDTO());

        assertThat(page.getList()).isEmpty();
        assertThat(page.isHasMore()).isFalse();
    }
}
