package online.longlian.app.controller.open;

import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.pojo.bo.project.ProjectAttachmentDownloadResultBO;
import online.longlian.app.pojo.bo.project.ProjectAttachmentResultBO;
import online.longlian.app.pojo.bo.project.ProjectDetailResultBO;
import online.longlian.app.pojo.bo.project.ProjectTypeInfoResultBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetQueryParamsBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetResultBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetResultBO.TaskAssigneeResultBO;
import online.longlian.app.pojo.dto.open.OpenProjectItemListDTO;
import online.longlian.app.pojo.dto.open.OpenProjectMemberListDTO;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import online.longlian.app.pojo.vo.open.OpenProjectAttachmentVO;
import online.longlian.app.pojo.vo.open.OpenProjectDetailVO;
import online.longlian.app.pojo.vo.open.OpenProjectItemVO;
import online.longlian.app.pojo.vo.open.OpenProjectMemberVO;
import online.longlian.app.pojo.vo.open.OpenProjectTypeVO;
import online.longlian.app.pojo.vo.open.OpenProjectWorkflowPresetVO;
import online.longlian.app.pojo.vo.open.OpenReadUrlVO;
import online.longlian.app.service.project.ProjectAttachmentService;
import online.longlian.app.service.project.ProjectService;
import online.longlian.app.service.project.ProjectWorkflowPresetService;
import online.longlian.common.enumeration.ProjectStatus;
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
class OpenProjectReadControllerTest {

    @Mock
    private ProjectService projectService;
    @Mock
    private ProjectAttachmentService projectAttachmentService;
    @Mock
    private online.longlian.app.service.project.ProjectMaintainerService projectMaintainerService;
    @Mock
    private ProjectWorkflowPresetService projectWorkflowPresetService;
    @Mock
    private OpenProjectMemberService openProjectMemberService;
    @Mock
    private OpenProjectItemService openProjectItemService;

    private OpenProjectReadController controller;

    private final OpenApiPrincipal principal = new OpenApiPrincipal(1L, 11L, 22L);

    @BeforeEach
    void setUp() {
        controller = new OpenProjectReadController(
                projectService, projectMaintainerService, projectAttachmentService, projectWorkflowPresetService,
                openProjectMemberService, openProjectItemService);
    }

    @Test
    void shouldDelegateMembersAndItemsDirectlyToOpenServices() {
        OpenProjectMemberListDTO memberDto = new OpenProjectMemberListDTO();
        OpenPageVO<OpenProjectMemberVO> expectedMembers = new OpenPageVO<>(List.of(), null, false);
        when(openProjectMemberService.listProjectMembers(50L, 22L, memberDto)).thenReturn(expectedMembers);

        OpenProjectItemListDTO itemDto = new OpenProjectItemListDTO();
        OpenPageVO<OpenProjectItemVO> expectedItems = new OpenPageVO<>(List.of(), null, false);
        when(openProjectItemService.listProjectItems(50L, 22L, itemDto)).thenReturn(expectedItems);

        assertThat(controller.listProjectMembers(principal, 50L, memberDto)).isSameAs(expectedMembers);
        assertThat(controller.listProjectItems(principal, 50L, itemDto)).isSameAs(expectedItems);
    }

    @Test
    void shouldMapProjectDetailTypesAndAttachments() {
        LocalDateTime now = LocalDateTime.of(2026, 3, 1, 12, 0, 0);
        when(projectService.getProjectDetail(50L, 11L, 22L)).thenReturn(ProjectDetailResultBO.builder()
                .id(50L).title("企划").alias("P").coverUrl("https://c").thumbnailUrl("https://t")
                .typeId(3L).typeName("漫画").status(ProjectStatus.IN_PROGRESS).description("简介")
                .creatorId(11L).creatorNickname("甲").leaderId(12L).leaderNickname("乙")
                .isCreator(true).isLeader(false).canManage(true).inWorkshop(true).hasItems(true)
                .progressPercent(60).claimedTaskCount(1).pendingTaskCount(2)
                .metadata("{\"tags\":[{\"key\":\"连载\",\"color\":\"blue\"}],\"fields\":[{\"name\":\"原作\",\"value\":\"作者\"}]}")
                .createdAt(now).updatedAt(now).build());

        OpenProjectDetailVO detail = controller.getProjectDetail(principal, 50L);
        assertThat(detail.getId()).isEqualTo(50L);
        assertThat(detail.isCreator()).isTrue();
        assertThat(detail.isLeader()).isFalse();
        assertThat(detail.isCanManage()).isTrue();
        assertThat(detail.isInWorkshop()).isTrue();
        assertThat(detail.isHasItems()).isTrue();
        assertThat(detail.getTypeName()).isEqualTo("漫画");
        assertThat(detail.getLeaderId()).isEqualTo(12L);
        assertThat(detail.getTags()).hasSize(1);
        assertThat(detail.getCustomFields()).hasSize(1);
        assertThat(detail.getStatus()).isEqualTo(ProjectStatus.IN_PROGRESS);

        when(projectService.getProjectTypes(22L)).thenReturn(List.of(
                ProjectTypeInfoResultBO.builder().id(3L).name("漫画")
                        .customFields(List.of(online.longlian.app.pojo.bo.project.type.ProjectTypeCustomFieldResultBO.builder()
                                .presetFieldId(9L).name("原作").required(true).build()))
                        .build()));
        List<OpenProjectTypeVO> types = controller.listProjectTypes(principal);
        assertThat(types).singleElement().satisfies(type -> {
            assertThat(type.getId()).isEqualTo(3L);
            assertThat(type.getName()).isEqualTo("漫画");
            assertThat(type.getCustomFields()).containsExactly(
                    new online.longlian.app.pojo.vo.open.OpenProjectTypeCustomFieldVO(9L, "原作", true));
        });

        when(projectAttachmentService.getProjectAttachments(any())).thenReturn(List.of(
                ProjectAttachmentResultBO.builder().id(77L).fileId(90L).fileName("参考.pdf").fileSize(1024L)
                        .fileMime("application/pdf").uploaderId(11L).uploaderName("甲").createdAt(now).build()));
        List<OpenProjectAttachmentVO> attachments = controller.listProjectAttachments(principal, 50L);
        assertThat(attachments).hasSize(1);
        assertThat(attachments.get(0).getId()).isEqualTo(77L);
        assertThat(attachments.get(0).getFileId()).isEqualTo(90L);
        assertThat(attachments.get(0).getName()).isEqualTo("参考.pdf");

        when(projectAttachmentService.getProjectAttachmentDownloadByFileId(any())).thenReturn(
                ProjectAttachmentDownloadResultBO.builder().readUrl("https://dl").expireAt(1700000L).build());
        OpenReadUrlVO readUrl = controller.getProjectAttachmentReadUrl(principal, 50L, 90L);
        assertThat(readUrl).isEqualTo(new OpenReadUrlVO("https://dl", 1700000L));
    }

    @Test
    void shouldMapWorkflowPresetAndHideUnusableTemplate() {
        when(projectWorkflowPresetService.getPreset(any())).thenReturn(ProjectWorkflowPresetResultBO.builder()
                .defaultTaskTemplateId(200L)
                .defaultTaskTemplateName("标准流程")
                .templateUsable(true)
                .assignees(List.of(TaskAssigneeResultBO.builder()
                        .baseTaskId(300L).baseTaskName("翻译").userId(400L).nickname("小a").build()))
                .build());

        OpenProjectWorkflowPresetVO usable = controller.getProjectWorkflowPreset(principal, 50L);
        ArgumentCaptor<ProjectWorkflowPresetQueryParamsBO> queryCaptor =
                ArgumentCaptor.forClass(ProjectWorkflowPresetQueryParamsBO.class);
        verify(projectWorkflowPresetService).getPreset(queryCaptor.capture());
        assertThat(queryCaptor.getValue().isAllowAdminOverride()).isTrue();
        assertThat(usable.getDefaultTaskTemplateId()).isEqualTo(200L);
        assertThat(usable.getDefaultTaskTemplateName()).isEqualTo("标准流程");
        assertThat(usable.getAssignees()).hasSize(1);
        assertThat(usable.getAssignees().getFirst().getBaseTaskId()).isEqualTo(300L);
        assertThat(usable.getAssignees().getFirst().getUserId()).isEqualTo(400L);

        when(projectWorkflowPresetService.getPreset(any())).thenReturn(ProjectWorkflowPresetResultBO.builder()
                .defaultTaskTemplateId(201L)
                .defaultTaskTemplateName("不可用流程模板")
                .templateUsable(false)
                .assignees(List.of())
                .build());

        OpenProjectWorkflowPresetVO unusable = controller.getProjectWorkflowPreset(principal, 50L);
        assertThat(unusable.getDefaultTaskTemplateId()).isNull();
        assertThat(unusable.getDefaultTaskTemplateName()).isNull();
        assertThat(unusable.getAssignees()).isEmpty();
    }
}
