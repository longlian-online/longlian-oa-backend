package online.longlian.app.controller.open;

import online.longlian.app.common.enumeration.PlazaStageScope;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.common.util.OpenCursorCodec;
import online.longlian.app.pojo.bo.open.OpenCursorBO;
import online.longlian.app.pojo.bo.workflow.basetask.PlazaTaskTypeOptionResultBO;
import online.longlian.app.pojo.bo.workflow.plaza.PlazaProjectGroupResultBO;
import online.longlian.app.pojo.bo.workflow.plaza.PlazaTaskResultBO;
import online.longlian.app.pojo.bo.workflow.plaza.TaskPlazaKeysetParamsBO;
import online.longlian.app.pojo.bo.workflow.plaza.TaskPlazaKeysetResultBO;
import online.longlian.app.pojo.dto.open.OpenTaskPlazaListDTO;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import online.longlian.app.pojo.vo.open.OpenPlazaProjectGroupVO;
import online.longlian.app.pojo.vo.open.OpenPlazaTaskVO;
import online.longlian.app.pojo.vo.open.OpenTaskTypeOptionVO;
import online.longlian.app.service.workflow.basetask.BaseTaskService;
import online.longlian.app.usecase.taskplaza.TaskPlazaService;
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
class OpenTaskPlazaServiceTest {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    @Mock
    private TaskPlazaService taskPlazaService;

    @Mock
    private BaseTaskService baseTaskService;

    private OpenTaskPlazaService openTaskPlazaService;

    @BeforeEach
    void setUp() {
        openTaskPlazaService = new OpenTaskPlazaService(taskPlazaService);
    }

    @Test
    void shouldGetTaskPlazaWithCursorAndMapGroupAndTasksToVO() {
        LocalDateTime cursorTime = LocalDateTime.of(2026, 2, 1, 9, 0, 0);
        LocalDateTime createdAt = LocalDateTime.of(2026, 2, 2, 11, 0, 0);
        LocalDateTime lastUpdatedAt = LocalDateTime.of(2026, 2, 3, 15, 0, 0);

        OpenTaskPlazaListDTO dto = new OpenTaskPlazaListDTO();
        dto.setBaseTaskId(7L);
        dto.setKeyword("翻译");
        dto.setStageScope(PlazaStageScope.ALL);
        dto.setLimit(15);
        dto.setCursor(OpenCursorCodec.encode(new OpenCursorBO(
                10L, cursorTime.atZone(BUSINESS_ZONE).toInstant().toEpochMilli())));

        PlazaTaskResultBO task = PlazaTaskResultBO.builder()
                .instanceId(201L).itemId(301L).itemTitle("第1话").nodeName("翻译")
                .baseTaskIcon("icon-hidden")
                .stageIndex(1).stageTotal(3).parallelTotal(2)
                .filledSlots(1).pendingSlots(1).slotIndex(2).slotTotal(2)
                .serialStep(1).createdAt(createdAt).isCurrentStage(true).build();
        PlazaProjectGroupResultBO groupWithTasks = PlazaProjectGroupResultBO.builder()
                .projectId(50L).title("企划A").typeName("漫画")
                .coverUrl("https://c").thumbnailUrl("https://t")
                .pendingCount(1).itemCount(1).tasks(List.of(task)).build();
        PlazaProjectGroupResultBO groupWithNullTasks = PlazaProjectGroupResultBO.builder()
                .projectId(51L).title("企划B").tasks(null).build();

        when(taskPlazaService.getTaskPlazaKeyset(any(TaskPlazaKeysetParamsBO.class)))
                .thenReturn(new TaskPlazaKeysetResultBO(
                        List.of(groupWithTasks, groupWithNullTasks), 51L, lastUpdatedAt, true));

        OpenPageVO<OpenPlazaProjectGroupVO> page = openTaskPlazaService.getTaskPlaza(22L, dto);

        ArgumentCaptor<TaskPlazaKeysetParamsBO> captor = ArgumentCaptor.forClass(TaskPlazaKeysetParamsBO.class);
        verify(taskPlazaService).getTaskPlazaKeyset(captor.capture());
        assertThat(captor.getValue().orgId()).isEqualTo(22L);
        assertThat(captor.getValue().baseTaskId()).isEqualTo(7L);
        assertThat(captor.getValue().keyword()).isEqualTo("翻译");
        assertThat(captor.getValue().stageScope()).isEqualTo(PlazaStageScope.ALL);
        assertThat(captor.getValue().afterProjectUpdatedAt()).isEqualTo(cursorTime);
        assertThat(captor.getValue().afterProjectId()).isEqualTo(10L);
        assertThat(captor.getValue().limit()).isEqualTo(15);

        assertThat(page.isHasMore()).isTrue();
        OpenCursorBO next = OpenCursorCodec.decode(page.getNextCursor());
        assertThat(next.afterId()).isEqualTo(51L);
        assertThat(next.afterUpdatedAtMillis())
                .isEqualTo(lastUpdatedAt.atZone(BUSINESS_ZONE).toInstant().toEpochMilli());

        assertThat(page.getList()).hasSize(2);
        OpenPlazaProjectGroupVO firstGroup = page.getList().get(0);
        assertThat(firstGroup.getProjectId()).isEqualTo(50L);
        assertThat(firstGroup.getTitle()).isEqualTo("企划A");
        assertThat(firstGroup.getTypeName()).isEqualTo("漫画");
        assertThat(firstGroup.getCoverUrl()).isEqualTo("https://c");
        assertThat(firstGroup.getThumbnailUrl()).isEqualTo("https://t");
        assertThat(firstGroup.getPendingCount()).isEqualTo(1);
        assertThat(firstGroup.getItemCount()).isEqualTo(1);
        assertThat(firstGroup.getTasks()).hasSize(1);

        OpenPlazaTaskVO taskVO = firstGroup.getTasks().get(0);
        assertThat(taskVO.getInstanceId()).isEqualTo(201L);
        assertThat(taskVO.getItemId()).isEqualTo(301L);
        assertThat(taskVO.getItemTitle()).isEqualTo("第1话");
        assertThat(taskVO.getNodeName()).isEqualTo("翻译");
        assertThat(taskVO.getStageIndex()).isEqualTo(1);
        assertThat(taskVO.getStageTotal()).isEqualTo(3);
        assertThat(taskVO.getParallelTotal()).isEqualTo(2);
        assertThat(taskVO.getFilledSlots()).isEqualTo(1);
        assertThat(taskVO.getPendingSlots()).isEqualTo(1);
        assertThat(taskVO.getSlotIndex()).isEqualTo(2);
        assertThat(taskVO.getSlotTotal()).isEqualTo(2);
        assertThat(taskVO.getSerialStep()).isEqualTo(1);
        assertThat(taskVO.getCreatedAt()).isEqualTo(createdAt);
        assertThat(taskVO.getIsCurrentStage()).isTrue();

        assertThat(page.getList().get(1).getTasks()).isEmpty();
    }

    @Test
    void shouldReturnNoNextCursorWhenLastPageOrLastProjectIdNull() {
        OpenTaskPlazaListDTO dto = new OpenTaskPlazaListDTO();
        when(taskPlazaService.getTaskPlazaKeyset(any(TaskPlazaKeysetParamsBO.class)))
                .thenReturn(new TaskPlazaKeysetResultBO(List.of(), null, null, false))
                .thenReturn(new TaskPlazaKeysetResultBO(List.of(), null, null, true));

        OpenPageVO<OpenPlazaProjectGroupVO> page1 = openTaskPlazaService.getTaskPlaza(22L, dto);
        OpenPageVO<OpenPlazaProjectGroupVO> page2 = openTaskPlazaService.getTaskPlaza(22L, dto);

        assertThat(page1.isHasMore()).isFalse();
        assertThat(page1.getNextCursor()).isNull();
        assertThat(page2.isHasMore()).isFalse();
        assertThat(page2.getNextCursor()).isNull();
    }

    @Test
    void shouldRejectCursorWithoutTimestamp() {
        OpenTaskPlazaListDTO dto = new OpenTaskPlazaListDTO();
        dto.setCursor(OpenCursorCodec.encode(new OpenCursorBO(1L, null)));

        assertThatThrownBy(() -> openTaskPlazaService.getTaskPlaza(22L, dto))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());
    }

    @Test
    void shouldDelegateThroughOpenTaskPlazaController() {
        OpenTaskPlazaController controller = new OpenTaskPlazaController(openTaskPlazaService, baseTaskService);
        OpenApiPrincipal principal = new OpenApiPrincipal(1L, 11L, 22L);
        when(taskPlazaService.getTaskPlazaKeyset(any(TaskPlazaKeysetParamsBO.class)))
                .thenReturn(new TaskPlazaKeysetResultBO(List.of(), null, null, false));
        when(baseTaskService.listPlazaTaskTypes(22L))
                .thenReturn(List.of(new PlazaTaskTypeOptionResultBO(7L, "翻译")));

        OpenPageVO<OpenPlazaProjectGroupVO> page = controller.getTaskPlaza(principal, new OpenTaskPlazaListDTO());
        List<OpenTaskTypeOptionVO> types = controller.listTaskTypes(principal);

        assertThat(page.getList()).isEmpty();
        assertThat(types).containsExactly(new OpenTaskTypeOptionVO(7L, "翻译"));
    }
}
