package online.longlian.app.controller.open;

import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.common.util.OpenCursorCodec;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.pojo.bo.common.ResourceReadUrlGetResultBO;
import online.longlian.app.pojo.bo.open.OpenCursorBO;
import online.longlian.app.pojo.dto.open.OpenProjectListDTO;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import online.longlian.app.pojo.vo.open.OpenProjectVO;
import online.longlian.common.enumeration.ProjectStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OpenProjectServiceTest {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    @Mock
    private ProjectMapper projectMapper;

    @Mock
    private ResourceService resourceService;

    private OpenProjectService openProjectService;

    @BeforeEach
    void setUp() {
        openProjectService = new OpenProjectService(projectMapper, resourceService);
    }

    @Test
    void shouldReturnEmptyPageWhenNoProjectsMatched() {
        when(projectMapper.selectList(any())).thenReturn(List.of());

        OpenPageVO<OpenProjectVO> page = openProjectService.listProjects(11L, 22L, new OpenProjectListDTO());

        assertThat(page.getList()).isEmpty();
        assertThat(page.getNextCursor()).isNull();
        assertThat(page.isHasMore()).isFalse();
        verifyNoInteractions(resourceService);
    }

    @Test
    void shouldPageProjectsWithCursorAndUpdatedSinceAndMapAllFields() {
        LocalDateTime createdAt = LocalDateTime.of(2026, 2, 1, 9, 0, 0);
        LocalDateTime updatedAt1 = LocalDateTime.of(2026, 2, 2, 10, 0, 0);
        LocalDateTime updatedAt2 = LocalDateTime.of(2026, 2, 3, 10, 0, 0);

        Project p1 = Project.builder()
                .id(101L).orgId(22L).title("企划一").alias("P1")
                .coverFileId(501L).thumbnailFileId(502L)
                .status(ProjectStatus.IN_PROGRESS).creatorId(11L)
                .createdAt(createdAt).updatedAt(updatedAt1).build();
        Project p2 = Project.builder()
                .id(102L).orgId(22L).title("企划二").alias("P2")
                .coverFileId(0L).thumbnailFileId(null)
                .status(ProjectStatus.COMPLETED).creatorId(99L)
                .createdAt(createdAt).updatedAt(updatedAt2).build();
        when(projectMapper.selectList(any())).thenReturn(List.of(p1, p2));

        Map<Long, ResourceReadUrlGetResultBO> readUrls = new HashMap<>();
        readUrls.put(501L, new ResourceReadUrlGetResultBO("https://cdn.test/cover", 22L, "cover"));
        readUrls.put(502L, null);
        when(resourceService.getResourceReadUrls(anyList())).thenReturn(readUrls);

        OpenProjectListDTO dto = new OpenProjectListDTO();
        dto.setLimit(1);
        dto.setUpdatedSince("2026-01-01 00:00:00");
        dto.setCursor(OpenCursorCodec.encode(new OpenCursorBO(
                100L, createdAt.atZone(BUSINESS_ZONE).toInstant().toEpochMilli())));

        OpenPageVO<OpenProjectVO> page = openProjectService.listProjects(11L, 22L, dto);

        assertThat(page.isHasMore()).isTrue();
        OpenCursorBO decoded = OpenCursorCodec.decode(page.getNextCursor());
        assertThat(decoded.afterId()).isEqualTo(101L);
        assertThat(decoded.afterUpdatedAtMillis())
                .isEqualTo(updatedAt1.atZone(BUSINESS_ZONE).toInstant().toEpochMilli());

        assertThat(page.getList()).hasSize(1);
        OpenProjectVO vo = page.getList().get(0);
        assertThat(vo.getId()).isEqualTo(101L);
        assertThat(vo.getTitle()).isEqualTo("企划一");
        assertThat(vo.getAlias()).isEqualTo("P1");
        assertThat(vo.getCoverUrl()).isEqualTo("https://cdn.test/cover");
        assertThat(vo.getThumbnailUrl()).isNull();
        assertThat(vo.getStatus()).isEqualTo(ProjectStatus.IN_PROGRESS);
        assertThat(vo.isCreator()).isTrue();
        assertThat(vo.getCreatedAt()).isEqualTo(createdAt);
        assertThat(vo.getUpdatedAt()).isEqualTo(updatedAt1);
    }

    @Test
    void shouldSkipResourceLookupWhenNoPositiveFileIdsAndReturnLastPage() {
        Project project = Project.builder()
                .id(201L).orgId(22L).title("无封面企划").creatorId(99L)
                .coverFileId(0L).thumbnailFileId(null).build();
        when(projectMapper.selectList(any())).thenReturn(List.of(project));

        OpenProjectController controller = new OpenProjectController(openProjectService);
        OpenPageVO<OpenProjectVO> page = controller.listProjects(
                new OpenApiPrincipal(1L, 11L, 22L), new OpenProjectListDTO());

        assertThat(page.isHasMore()).isFalse();
        assertThat(page.getNextCursor()).isNull();
        assertThat(page.getList()).hasSize(1);
        assertThat(page.getList().get(0).isCreator()).isFalse();
        assertThat(page.getList().get(0).getCoverUrl()).isNull();
        verifyNoInteractions(resourceService);
    }
}
