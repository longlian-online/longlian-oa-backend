package online.longlian.app.controller.open;

import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.common.util.OpenCursorCodec;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.ProjectTypeMapper;
import online.longlian.app.pojo.bo.common.ResourceReadUrlGetResultBO;
import online.longlian.app.pojo.bo.open.OpenCursorBO;
import online.longlian.app.pojo.dto.open.OpenProjectListDTO;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import online.longlian.app.pojo.vo.open.OpenProjectVO;
import online.longlian.app.service.project.PlanningAccessPolicy;
import online.longlian.app.service.user.UserSummaryResolver;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OpenProjectServiceTest {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    @Mock
    private ProjectMapper projectMapper;

    @Mock
    private ResourceService resourceService;

    @Mock
    private online.longlian.app.mapper.ProjectMaintainerMapper projectMaintainerMapper;

    @Mock
    private ProjectTypeMapper projectTypeMapper;

    @Mock
    private UserSummaryResolver userSummaryResolver;

    @Mock
    private PlanningAccessPolicy planningAccessPolicy;

    private OpenProjectService openProjectService;

    @BeforeEach
    void setUp() {
        openProjectService = new OpenProjectService(
                projectMapper, projectMaintainerMapper, resourceService, projectTypeMapper, userSummaryResolver, planningAccessPolicy);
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
        OpenProjectService fullService = new OpenProjectService(
                projectMapper, projectMaintainerMapper, resourceService, typeMapper, userResolver, planningAccessPolicy);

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

    @Test
    void shouldResolveCanManageOncePerPageAndShortCircuitWhenAllLedByUser() {
        PlanningAccessPolicy policy = mock(PlanningAccessPolicy.class);
        OpenProjectService serviceWithPolicy = new OpenProjectService(
                projectMapper, projectMaintainerMapper, resourceService, projectTypeMapper, userSummaryResolver, policy);

        // 全页均由当前用户负责：短路，不查 PlanningAccessPolicy
        Project ownOnly = Project.builder()
                .id(401L).orgId(22L).title("本人负责").creatorId(11L).leaderId(11L)
                .status(ProjectStatus.IN_PROGRESS).build();
        when(projectMapper.selectList(any())).thenReturn(List.of(ownOnly));
        OpenPageVO<OpenProjectVO> ownPage = serviceWithPolicy.listProjects(11L, 22L, new OpenProjectListDTO());
        assertThat(ownPage.getList()).singleElement().satisfies(vo -> {
            assertThat(vo.isLeader()).isTrue();
            assertThat(vo.isCanManage()).isTrue();
        });
        verifyNoInteractions(policy);

        // 页内存在他人负责企划且当前用户具备企划代管权：整页只查一次，全部 canManage=true
        Project other1 = Project.builder()
                .id(402L).orgId(22L).title("他人企划1").creatorId(99L).leaderId(99L)
                .status(ProjectStatus.IN_PROGRESS).build();
        Project other2 = Project.builder()
                .id(403L).orgId(22L).title("他人企划2").creatorId(88L).leaderId(88L)
                .status(ProjectStatus.IN_PROGRESS).build();
        when(projectMapper.selectList(any())).thenReturn(List.of(ownOnly, other1, other2));
        when(policy.hasPlanningOverride(22L, 11L)).thenReturn(true);

        OpenPageVO<OpenProjectVO> overridePage = serviceWithPolicy.listProjects(11L, 22L, new OpenProjectListDTO());
        assertThat(overridePage.getList()).hasSize(3);
        assertThat(overridePage.getList().get(0).isLeader()).isTrue();
        assertThat(overridePage.getList().get(0).isCanManage()).isTrue();
        assertThat(overridePage.getList().get(1).isLeader()).isFalse();
        assertThat(overridePage.getList().get(1).isCanManage()).isTrue();
        assertThat(overridePage.getList().get(2).isLeader()).isFalse();
        assertThat(overridePage.getList().get(2).isCanManage()).isTrue();
        verify(policy, times(1)).hasPlanningOverride(22L, 11L);

        // 无企划代管权时：仅本人负责企划 canManage=true，他人企划 canManage=false
        when(policy.hasPlanningOverride(22L, 11L)).thenReturn(false);
        OpenPageVO<OpenProjectVO> regularPage = serviceWithPolicy.listProjects(11L, 22L, new OpenProjectListDTO());
        assertThat(regularPage.getList().get(0).isCanManage()).isTrue();
        assertThat(regularPage.getList().get(1).isCanManage()).isFalse();
        assertThat(regularPage.getList().get(2).isCanManage()).isFalse();
    }
}
