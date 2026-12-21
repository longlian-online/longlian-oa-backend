package online.longlian.app.controller.open;

import online.longlian.app.common.enumeration.WorkshopBlockerScope;
import online.longlian.app.common.enumeration.WorkshopBlockerType;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerItemResultBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerListParamsBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerPageResultBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerProjectResultBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerSlotResultBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerSummaryBO;
import online.longlian.app.pojo.dto.open.OpenProjectListDTO;
import online.longlian.app.pojo.dto.open.OpenWorkshopBlockerListDTO;
import online.longlian.app.pojo.dto.open.OpenWorkshopProjectListDTO;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import online.longlian.app.pojo.vo.open.OpenProjectVO;
import online.longlian.app.pojo.vo.open.OpenWorkshopBlockerPageVO;
import online.longlian.app.usecase.workshop.WorkshopBlockerService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OpenWorkshopControllerTest {

    @Mock
    private WorkshopBlockerService workshopBlockerService;
    @Mock
    private OpenProjectService openProjectService;

    @InjectMocks
    private OpenWorkshopController controller;

    private final OpenApiPrincipal principal = new OpenApiPrincipal(1L, 10L, 20L);

    @Test
    void listWorkshopBlockers_defaultsToMineAndForwardsScopeWithCanViewOrgAndMine() {
        LocalDateTime now = LocalDateTime.of(2026, 6, 1, 10, 0);
        WorkshopBlockerSlotResultBO slot = new WorkshopBlockerSlotResultBO(
                501L, WorkshopBlockerType.CLAIMED_STALE, "翻译", 1, 2, null,
                88L, "译者A", "https://avatar-hidden", now, 48L, 2, true, now);
        WorkshopBlockerItemResultBO item = new WorkshopBlockerItemResultBO(
                201L, "第1话", 1, 3, 1, 2, false, 48L, 2, List.of(slot));
        WorkshopBlockerProjectResultBO proj = new WorkshopBlockerProjectResultBO(
                101L, "企划A", "漫画", "https://thumb", 10L, "负责人", "https://leader-avatar",
                true, 48L, 2, List.of(item));
        when(workshopBlockerService.getWorkshopBlockers(any())).thenReturn(
                new WorkshopBlockerPageResultBO(true, new WorkshopBlockerSummaryBO(1, 0, 1, 0), 1L, List.of(proj)));

        OpenWorkshopBlockerListDTO dto = new OpenWorkshopBlockerListDTO();
        dto.setScope(null);
        dto.setTypeId(3L);
        dto.setOnlyRejected(true);
        OpenWorkshopBlockerPageVO vo = controller.listWorkshopBlockers(principal, dto);

        ArgumentCaptor<WorkshopBlockerListParamsBO> captor = ArgumentCaptor.forClass(WorkshopBlockerListParamsBO.class);
        verify(workshopBlockerService).getWorkshopBlockers(captor.capture());
        assertThat(captor.getValue().getScope()).isEqualTo(WorkshopBlockerScope.MINE);
        assertThat(captor.getValue().getTypeId()).isEqualTo(3L);

        assertThat(vo.isCanViewOrg()).isTrue();
        assertThat(vo.getTotal()).isEqualTo(1L);
        assertThat(vo.getSummary().getClaimedStaleItemCount()).isEqualTo(1);
        assertThat(vo.getList()).singleElement().satisfies(p -> {
            assertThat(p.getProjectId()).isEqualTo(101L);
            assertThat(p.isMine()).isTrue();
            assertThat(p.getItems()).singleElement().satisfies(i -> {
                assertThat(i.getItemId()).isEqualTo(201L);
                assertThat(i.getSlots()).singleElement().satisfies(s -> {
                    assertThat(s.getInstanceId()).isEqualTo(501L);
                    assertThat(s.isWasRejected()).isTrue();
                });
            });
        });

        // 显式传 scope=ORG 时透传给底层服务并映射 mine=false
        WorkshopBlockerProjectResultBO otherProj = new WorkshopBlockerProjectResultBO(
                102L, "他人企划B", "漫画", "https://thumb2", 99L, "其他负责人", "https://leader-avatar-2",
                false, 24L, 1, List.of(item));
        when(workshopBlockerService.getWorkshopBlockers(any())).thenReturn(
                new WorkshopBlockerPageResultBO(true, new WorkshopBlockerSummaryBO(1, 0, 1, 0), 1L, List.of(otherProj)));

        OpenWorkshopBlockerListDTO orgDto = new OpenWorkshopBlockerListDTO();
        orgDto.setScope(WorkshopBlockerScope.ORG);
        OpenWorkshopBlockerPageVO orgVo = controller.listWorkshopBlockers(principal, orgDto);

        ArgumentCaptor<WorkshopBlockerListParamsBO> orgCaptor = ArgumentCaptor.forClass(WorkshopBlockerListParamsBO.class);
        verify(workshopBlockerService, org.mockito.Mockito.times(2)).getWorkshopBlockers(orgCaptor.capture());
        assertThat(orgCaptor.getValue().getScope()).isEqualTo(WorkshopBlockerScope.ORG);
        assertThat(orgVo.isCanViewOrg()).isTrue();
        assertThat(orgVo.getList()).singleElement().satisfies(p -> {
            assertThat(p.getProjectId()).isEqualTo(102L);
            assertThat(p.isMine()).isFalse();
        });
    }

    @Test
    void listWorkshopProjects_delegatesWithInWorkshopTrue() {
        OpenPageVO<OpenProjectVO> expected = new OpenPageVO<>(List.of(), null, false);
        when(openProjectService.listProjects(eq(10L), eq(20L), any())).thenReturn(expected);

        OpenWorkshopProjectListDTO dto = new OpenWorkshopProjectListDTO();
        dto.setKeyword("测试");
        dto.setOnlyLeader(true);
        assertThat(controller.listWorkshopProjects(principal, dto)).isSameAs(expected);

        ArgumentCaptor<OpenProjectListDTO> captor = ArgumentCaptor.forClass(OpenProjectListDTO.class);
        verify(openProjectService).listProjects(eq(10L), eq(20L), captor.capture());
        assertThat(captor.getValue().getInWorkshop()).isTrue();
        assertThat(captor.getValue().getOnlyLeader()).isTrue();
        assertThat(captor.getValue().getKeyword()).isEqualTo("测试");
    }
}
