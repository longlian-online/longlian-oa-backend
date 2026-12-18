package online.longlian.app.usecase.workshop;

import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.common.ResourceReadUrlGetResultBO;
import online.longlian.app.pojo.bo.project.workshop.WorkshopProjectInfoResultBO;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.service.user.UserSummaryResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkshopAssemblerTest {

    @Mock
    private UserMapper userMapper;

    @Mock
    private ResourceService resourceService;

    @Mock
    private TaskSubmissionMapper taskSubmissionMapper;

    private WorkshopAssembler assembler;

    @BeforeEach
    void setUp() {
        assembler = new WorkshopAssembler(
                new UserSummaryResolver(userMapper, resourceService),
                resourceService, taskSubmissionMapper);
    }

    @Test
    void assembleProjectList_emptyList_returnsEmptyList() {
        List<WorkshopProjectInfoResultBO> result = assembler.assembleProjectList(Collections.emptyList());

        assertTrue(result.isEmpty());
        verify(resourceService, never()).getResourceReadUrls(anyList());
        verify(userMapper, never()).selectBatchIds(anyList());
    }

    @Test
    void assembleProjectList_projectWithCoverAndCreatorAvatar_populatesUrls() {
        Project project = Project.builder()
                .id(1L)
                .title("Project A")
                .coverFileId(200L)
                .creatorId(10L).leaderId(10L)
                .build();
        User creator = User.builder().id(10L).avatarFileId(300L).build();

        when(userMapper.selectBatchIds(List.of(10L))).thenReturn(List.of(creator));
        when(resourceService.getResourceReadUrls(List.of(200L)))
                .thenReturn(Map.of(200L, new ResourceReadUrlGetResultBO("https://cdn/cover.png", 1L, "c")));
        when(resourceService.getResourceReadUrls(List.of(300L)))
                .thenReturn(Map.of(300L, new ResourceReadUrlGetResultBO("https://cdn/avatar.png", 1L, "a")));

        List<WorkshopProjectInfoResultBO> result = assembler.assembleProjectList(List.of(project));

        assertEquals(1, result.size());
        WorkshopProjectInfoResultBO vo = result.get(0);
        assertEquals(1L, vo.getId());
        assertEquals("Project A", vo.getTitle());
        assertEquals("https://cdn/cover.png", vo.getCoverUrl());
        assertEquals("https://cdn/avatar.png?eo-img.resize=w/64/h/64", vo.getCreatorAvatarUrl());
    }

    @Test
    void assembleProjectList_projectNoCoverNullCreatorAvatar_nullUrls() {
        Project project = Project.builder()
                .id(2L)
                .title("Project B")
                .coverFileId(null)
                .creatorId(10L).leaderId(10L)
                .build();
        User creator = User.builder().id(10L).avatarFileId(null).build();

        when(userMapper.selectBatchIds(List.of(10L))).thenReturn(List.of(creator));

        List<WorkshopProjectInfoResultBO> result = assembler.assembleProjectList(List.of(project));

        assertEquals(1, result.size());
        assertNull(result.get(0).getCoverUrl());
        assertNull(result.get(0).getCreatorAvatarUrl());
        verify(resourceService, never()).getResourceReadUrls(anyList());
    }

    @Test
    void assembleProjectList_projectWithZeroCoverFileId_treatedAsNoCover() {
        Project project = Project.builder()
                .id(3L)
                .title("Project C")
                .coverFileId(0L)
                .creatorId(10L).leaderId(10L)
                .build();
        User creator = User.builder().id(10L).avatarFileId(0L).build();

        when(userMapper.selectBatchIds(List.of(10L))).thenReturn(List.of(creator));

        List<WorkshopProjectInfoResultBO> result = assembler.assembleProjectList(List.of(project));

        assertEquals(1, result.size());
        assertNull(result.get(0).getCoverUrl());
        verify(resourceService, never()).getResourceReadUrls(anyList());
    }

    @Test
    void assembleProjectList_thumbnailAndAvatarResized_coverStaysOriginal() {
        Project plain = Project.builder()
                .id(1L)
                .title("Plain")
                .coverFileId(200L)
                .thumbnailFileId(400L)
                .creatorId(10L).leaderId(10L)
                .build();
        Project signed = Project.builder()
                .id(2L)
                .title("Signed")
                .thumbnailFileId(401L)
                .creatorId(10L).leaderId(10L)
                .build();
        User creator = User.builder().id(10L).avatarFileId(300L).build();

        when(userMapper.selectBatchIds(List.of(10L))).thenReturn(List.of(creator));
        when(resourceService.getResourceReadUrls(List.of(200L)))
                .thenReturn(Map.of(200L, new ResourceReadUrlGetResultBO("https://cdn/cover.png", 1L, "c")));
        when(resourceService.getResourceReadUrls(List.of(400L, 401L)))
                .thenReturn(Map.of(
                        400L, new ResourceReadUrlGetResultBO("https://cdn/thumb.png", 1L, "t"),
                        401L, new ResourceReadUrlGetResultBO("https://cdn/thumb.png?token=abc&t=1", 1L, "t")));
        when(resourceService.getResourceReadUrls(List.of(300L)))
                .thenReturn(Map.of(300L, new ResourceReadUrlGetResultBO("https://cdn/avatar.png", 1L, "a")));

        List<WorkshopProjectInfoResultBO> result = assembler.assembleProjectList(List.of(plain, signed));

        assertEquals("https://cdn/thumb.png?eo-img.resize=w/144/h/144", result.get(0).getThumbnailUrl());
        assertEquals("https://cdn/cover.png", result.get(0).getCoverUrl());
        assertEquals("https://cdn/avatar.png?eo-img.resize=w/64/h/64", result.get(0).getCreatorAvatarUrl());
        assertEquals("https://cdn/thumb.png?token=abc&t=1&eo-img.resize=w/144/h/144",
                result.get(1).getThumbnailUrl());
        assertNull(result.get(1).getCoverUrl());
    }
}
