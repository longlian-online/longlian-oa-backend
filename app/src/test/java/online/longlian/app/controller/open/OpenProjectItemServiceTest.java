package online.longlian.app.controller.open;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.util.OpenCursorCodec;
import online.longlian.app.pojo.bo.open.OpenCursorBO;
import online.longlian.app.pojo.bo.workflow.item.ItemKeysetListParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemKeysetListResultBO;
import online.longlian.app.pojo.bo.workflow.item.ProjectItemListResultBO;
import online.longlian.app.pojo.bo.workflow.item.ProjectItemNodeResultBO;
import online.longlian.app.pojo.dto.open.OpenProjectItemListDTO;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import online.longlian.app.pojo.vo.open.OpenProjectItemVO;
import online.longlian.app.service.workflow.item.ItemService;
import online.longlian.common.enumeration.ItemStatus;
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
class OpenProjectItemServiceTest {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    @Mock
    private ItemService itemService;

    private OpenProjectItemService openProjectItemService;

    @BeforeEach
    void setUp() {
        openProjectItemService = new OpenProjectItemService(itemService);
    }

    @Test
    void shouldListProjectItemsWithCursorFiltersAndUpdatedSince() {
        LocalDateTime cursorTime = LocalDateTime.of(2026, 2, 1, 8, 0, 0);
        LocalDateTime createdAt = LocalDateTime.of(2026, 2, 1, 7, 0, 0);
        LocalDateTime updatedAt = LocalDateTime.of(2026, 2, 5, 16, 0, 0);

        OpenProjectItemListDTO dto = new OpenProjectItemListDTO();
        dto.setKeyword("第1话");
        dto.setStatus(ItemStatus.IN_PROGRESS);
        dto.setLimit(20);
        dto.setUpdatedSince("2026-01-01 00:00:00");
        dto.setCursor(OpenCursorCodec.encode(new OpenCursorBO(
                10L, cursorTime.atZone(BUSINESS_ZONE).toInstant().toEpochMilli())));

        ProjectItemListResultBO rowWithStatus = ProjectItemListResultBO.builder()
                .id(11L).title("第1话").status(ItemStatus.IN_PROGRESS)
                .currentNodeName("嵌字").progressPercent(50).hasSubmissionRecord(true)
                .createdAt(createdAt).updatedAt(updatedAt)
                .nodes(List.of(ProjectItemNodeResultBO.builder()
                        .taskInstanceId(9001L).baseTaskId(301L).name("嵌字")
                        .sort(1).parallelSort(0).taskStatus(TaskInstanceStatus.CLAIMED).revision(2L).build()))
                .build();
        ProjectItemListResultBO rowWithNullStatus = ProjectItemListResultBO.builder()
                .id(12L).title("第2话").status(null)
                .currentNodeName(null).progressPercent(0).hasSubmissionRecord(false)
                .createdAt(createdAt).updatedAt(updatedAt).nodes(null).build();

        when(itemService.listProjectItemsKeyset(any(ItemKeysetListParamsBO.class)))
                .thenReturn(new ItemKeysetListResultBO(List.of(rowWithStatus, rowWithNullStatus), 12L, updatedAt, true));

        OpenPageVO<OpenProjectItemVO> page = openProjectItemService.listProjectItems(50L, 22L, dto);

        ArgumentCaptor<ItemKeysetListParamsBO> captor = ArgumentCaptor.forClass(ItemKeysetListParamsBO.class);
        verify(itemService).listProjectItemsKeyset(captor.capture());
        assertThat(captor.getValue().projectId()).isEqualTo(50L);
        assertThat(captor.getValue().orgId()).isEqualTo(22L);
        assertThat(captor.getValue().keyword()).isEqualTo("第1话");
        assertThat(captor.getValue().status()).isEqualTo(ItemStatus.IN_PROGRESS);
        assertThat(captor.getValue().afterUpdatedAt()).isEqualTo(cursorTime);
        assertThat(captor.getValue().afterId()).isEqualTo(10L);
        assertThat(captor.getValue().updatedSince()).isEqualTo(LocalDateTime.of(2026, 1, 1, 0, 0, 0));
        assertThat(captor.getValue().limit()).isEqualTo(20);

        assertThat(page.isHasMore()).isTrue();
        OpenCursorBO next = OpenCursorCodec.decode(page.getNextCursor());
        assertThat(next.afterId()).isEqualTo(12L);
        assertThat(next.afterUpdatedAtMillis())
                .isEqualTo(updatedAt.atZone(BUSINESS_ZONE).toInstant().toEpochMilli());

        assertThat(page.getList()).hasSize(2);
        OpenProjectItemVO first = page.getList().get(0);
        assertThat(first.getId()).isEqualTo(11L);
        assertThat(first.getTitle()).isEqualTo("第1话");
        assertThat(first.getStatus()).isEqualTo(ItemStatus.IN_PROGRESS);
        assertThat(first.getCurrentNodeName()).isEqualTo("嵌字");
        assertThat(first.getProgressPercent()).isEqualTo(50);
        assertThat(first.getHasSubmissionRecord()).isTrue();
        assertThat(first.getCreatedAt()).isEqualTo(createdAt);
        assertThat(first.getUpdatedAt()).isEqualTo(updatedAt);
        assertThat(first.getNodes()).singleElement().satisfies(node -> {
            assertThat(node.getTaskInstanceId()).isEqualTo(9001L);
            assertThat(node.getBaseTaskId()).isEqualTo(301L);
            assertThat(node.getName()).isEqualTo("嵌字");
            assertThat(node.getSort()).isEqualTo(1);
            assertThat(node.getParallelSort()).isEqualTo(0);
            assertThat(node.getTaskStatus()).isEqualTo(TaskInstanceStatus.CLAIMED);
            assertThat(node.getRevision()).isEqualTo(2L);
        });
        assertThat(page.getList().get(1).getStatus()).isNull();
        assertThat(page.getList().get(1).getNodes()).isEmpty();
    }

    @Test
    void shouldReturnNoNextCursorWhenLastPageOrLastIdNull() {
        OpenProjectItemListDTO dto = new OpenProjectItemListDTO();
        when(itemService.listProjectItemsKeyset(any(ItemKeysetListParamsBO.class)))
                .thenReturn(new ItemKeysetListResultBO(List.of(), null, null, false))
                .thenReturn(new ItemKeysetListResultBO(List.of(), null, null, true));

        OpenPageVO<OpenProjectItemVO> page1 = openProjectItemService.listProjectItems(50L, 22L, dto);
        OpenPageVO<OpenProjectItemVO> page2 = openProjectItemService.listProjectItems(50L, 22L, dto);

        assertThat(page1.isHasMore()).isFalse();
        assertThat(page1.getNextCursor()).isNull();
        assertThat(page2.isHasMore()).isFalse();
        assertThat(page2.getNextCursor()).isNull();
    }

    @Test
    void shouldRejectCursorWithoutTimestamp() {
        OpenProjectItemListDTO dto = new OpenProjectItemListDTO();
        dto.setCursor(OpenCursorCodec.encode(new OpenCursorBO(1L, null)));

        assertThatThrownBy(() -> openProjectItemService.listProjectItems(50L, 22L, dto))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());
    }
}
