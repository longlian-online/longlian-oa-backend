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

    @Test
    void shouldApplyKeywordLeaderAndWorkshopFiltersAndResolveTypeAndLeaderAndStructuredMetadata() {
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(
                new org.apache.ibatis.builder.MapperBuilderAssistant(
                        new com.baomidou.mybatisplus.core.MybatisConfiguration(), ""),
                Project.class);
        online.longlian.app.mapper.ProjectTypeMapper typeMapper = org.mockito.Mockito.mock(online.longlian.app.mapper.ProjectTypeMapper.class);
        online.longlian.app.service.user.UserSummaryResolver userResolver = org.mockito.Mockito.mock(online.longlian.app.service.user.UserSummaryResolver.class);
        OpenProjectService fullService = new OpenProjectService(projectMapper, resourceService, typeMapper, userResolver);

        Project project = Project.builder()
                .id(301L).orgId(22L).title("测试企划").alias("TP").description("简介")
                .typeId(8L).status(ProjectStatus.IN_PROGRESS)
                .creatorId(10L).leaderId(11L)
                .metadata("{\"tags\":[{\"key\":\"连载\",\"value\":\"周刊\",\"color\":\"blue\"}],\"fields\":[{\"name\":\"原作\",\"value\":\"甲\"}]}")
                .build();
        when(projectMapper.selectList(any())).thenReturn(List.of(project));
        when(typeMapper.selectBatchIds(List.of(8L))).thenReturn(List.of(
                online.longlian.app.pojo.entity.ProjectType.builder().id(8L).name("漫画").build()));
        when(userResolver.resolveByIds(List.of(11L))).thenReturn(Map.of(
                11L, new online.longlian.app.pojo.bo.common.UserSummaryBO(11L, "u11", "负责人A", null, null, null)));

        OpenProjectListDTO dto = new OpenProjectListDTO();
        dto.setKeyword("连载");
        dto.setStatus(ProjectStatus.IN_PROGRESS);
        dto.setTypeId(8L);
        dto.setOnlyLeader(true);
        dto.setInWorkshop(true);
        OpenPageVO<OpenProjectVO> page = fullService.listProjects(11L, 22L, dto);

        assertThat(page.getList()).singleElement().satisfies(vo -> {
            assertThat(vo.getTypeName()).isEqualTo("漫画");
            assertThat(vo.getLeaderId()).isEqualTo(11L);
            assertThat(vo.getLeaderNickname()).isEqualTo("负责人A");
            assertThat(vo.isLeader()).isTrue();
            assertThat(vo.isCreator()).isFalse();
            assertThat(vo.getTags()).containsExactly(
                    new online.longlian.app.pojo.vo.open.OpenProjectTagVO("连载", "周刊", "blue"));
            assertThat(vo.getCustomFields()).containsExactly(
                    new online.longlian.app.pojo.vo.open.OpenProjectCustomFieldVO("原作", "甲"));
        });

        OpenProjectListDTO outWorkshopDto = new OpenProjectListDTO();
        outWorkshopDto.setInWorkshop(false);
        assertThat(fullService.listProjects(11L, 22L, outWorkshopDto).getList()).hasSize(1);

        Project nullRefs = new Project();
        nullRefs.setId(99L);
        nullRefs.setTitle("无引用企划");
        nullRefs.setStatus(ProjectStatus.IN_PROGRESS);
        nullRefs.setUpdatedAt(java.time.LocalDateTime.of(2026, 12, 1, 10, 0));
        when(projectMapper.selectList(any())).thenReturn(List.of(nullRefs));
        assertThat(fullService.listProjects(11L, 22L, new OpenProjectListDTO()).getList()).hasSize(1);
    }
}
