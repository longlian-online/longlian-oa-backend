package online.longlian.app.controller.open;

import online.longlian.app.common.util.OpenCursorCodec;
import online.longlian.app.pojo.bo.open.OpenCursorBO;
import online.longlian.app.pojo.bo.project.ProjectMemberKeysetItemBO;
import online.longlian.app.pojo.bo.project.ProjectMemberKeysetParamsBO;
import online.longlian.app.pojo.bo.project.ProjectMemberKeysetResultBO;
import online.longlian.app.pojo.dto.open.OpenProjectMemberListDTO;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import online.longlian.app.pojo.vo.open.OpenProjectMemberVO;
import online.longlian.app.service.project.ProjectService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OpenProjectMemberServiceTest {

    @Mock
    private ProjectService projectService;

    private OpenProjectMemberService openProjectMemberService;

    @BeforeEach
    void setUp() {
        openProjectMemberService = new OpenProjectMemberService(projectService);
    }

    @Test
    void shouldListMembersWithIdOnlyCursorAndEncodeNextCursor() {
        LocalDateTime joinedAt = LocalDateTime.of(2026, 1, 10, 8, 0, 0);
        LocalDateTime lastSubmittedAt = LocalDateTime.of(2026, 2, 10, 18, 0, 0);
        OpenProjectMemberListDTO dto = new OpenProjectMemberListDTO();
        dto.setLimit(5);
        dto.setCursor(OpenCursorCodec.encode(new OpenCursorBO(100L, null)));

        ProjectMemberKeysetItemBO member = new ProjectMemberKeysetItemBO(
                105L, "译者A", joinedAt, true, 4, lastSubmittedAt);
        when(projectService.getProjectMembersKeyset(any(ProjectMemberKeysetParamsBO.class)))
                .thenReturn(new ProjectMemberKeysetResultBO(List.of(member), 105L, true));

        OpenPageVO<OpenProjectMemberVO> page = openProjectMemberService.listProjectMembers(50L, 22L, dto);

        ArgumentCaptor<ProjectMemberKeysetParamsBO> captor =
                ArgumentCaptor.forClass(ProjectMemberKeysetParamsBO.class);
        verify(projectService).getProjectMembersKeyset(captor.capture());
        assertThat(captor.getValue().projectId()).isEqualTo(50L);
        assertThat(captor.getValue().orgId()).isEqualTo(22L);
        assertThat(captor.getValue().afterUserId()).isEqualTo(100L);
        assertThat(captor.getValue().limit()).isEqualTo(5);

        assertThat(page.isHasMore()).isTrue();
        OpenCursorBO next = OpenCursorCodec.decode(page.getNextCursor());
        assertThat(next.afterId()).isEqualTo(105L);
        assertThat(next.afterUpdatedAtMillis()).isNull();

        assertThat(page.getList()).hasSize(1);
        OpenProjectMemberVO vo = page.getList().get(0);
        assertThat(vo.getUserId()).isEqualTo(105L);
        assertThat(vo.getNickname()).isEqualTo("译者A");
        assertThat(vo.getJoinedAt()).isEqualTo(joinedAt);
        assertThat(vo.isCreator()).isTrue();
        assertThat(vo.getCompletedCount()).isEqualTo(4);
        assertThat(vo.getLastSubmittedAt()).isEqualTo(lastSubmittedAt);
    }

    @Test
    void shouldReturnNoNextCursorWhenLastPageOrLastUserIdNull() {
        OpenProjectMemberListDTO dto = new OpenProjectMemberListDTO();
        when(projectService.getProjectMembersKeyset(any(ProjectMemberKeysetParamsBO.class)))
                .thenReturn(new ProjectMemberKeysetResultBO(List.of(), null, false))
                .thenReturn(new ProjectMemberKeysetResultBO(List.of(), null, true));

        OpenPageVO<OpenProjectMemberVO> page1 = openProjectMemberService.listProjectMembers(50L, 22L, dto);
        OpenPageVO<OpenProjectMemberVO> page2 = openProjectMemberService.listProjectMembers(50L, 22L, dto);

        assertThat(page1.isHasMore()).isFalse();
        assertThat(page1.getNextCursor()).isNull();
        assertThat(page2.isHasMore()).isFalse();
        assertThat(page2.getNextCursor()).isNull();
    }
}
