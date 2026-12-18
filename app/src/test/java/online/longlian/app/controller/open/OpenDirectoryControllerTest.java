package online.longlian.app.controller.open;

import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.pojo.bo.common.OrganizationMemberProfileResultBO;
import online.longlian.app.pojo.bo.common.TaskFormFieldBO;
import online.longlian.app.pojo.bo.organization.presetfield.OrganizationPresetFieldOptionBO;
import online.longlian.app.pojo.bo.organization.presettag.OrganizationPresetTagOptionBO;
import online.longlian.app.pojo.bo.workflow.basetask.BaseTaskOptionResultBO;
import online.longlian.app.pojo.vo.open.OpenBaseTaskOptionVO;
import online.longlian.app.pojo.vo.open.OpenMemberOptionVO;
import online.longlian.app.pojo.vo.open.OpenPresetFieldVO;
import online.longlian.app.pojo.vo.open.OpenPresetTagVO;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.service.organization.presetfield.OrganizationPresetFieldService;
import online.longlian.app.service.organization.presettag.OrganizationPresetTagService;
import online.longlian.app.service.workflow.basetask.BaseTaskService;
import online.longlian.common.enumeration.Status;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OpenDirectoryControllerTest {

    @Mock
    private OrganizationMembershipService organizationMembershipService;
    @Mock
    private OrganizationPresetFieldService organizationPresetFieldService;
    @Mock
    private OrganizationPresetTagService organizationPresetTagService;
    @Mock
    private BaseTaskService baseTaskService;

    @InjectMocks
    private OpenDirectoryController controller;

    private final OpenApiPrincipal principal = new OpenApiPrincipal(1L, 100L, 200L);

    @Test
    void listMembers_filtersByKeywordCaseInsensitivelyAndPreservesProjectMemberFlag() {
        when(organizationMembershipService.listEnabledMembers(200L, 999L)).thenReturn(List.of(
                new OrganizationMemberProfileResultBO(10L, "Alice_翻译", true),
                new OrganizationMemberProfileResultBO(11L, "Bob_校对", false),
                new OrganizationMemberProfileResultBO(12L, null, false)));

        List<OpenMemberOptionVO> all = controller.listMembers(principal, 999L, "  ");
        assertThat(all).hasSize(3);
        assertThat(all.get(0).isProjectMember()).isTrue();

        List<OpenMemberOptionVO> filtered = controller.listMembers(principal, 999L, " alice ");
        assertThat(filtered).containsExactly(new OpenMemberOptionVO(10L, "Alice_翻译", true));
    }

    @Test
    void listPresetFieldsAndTagsAndBaseTasks_mapsOptionsForCurrentOrganization() {
        when(organizationPresetFieldService.listPresetFieldOptions(200L)).thenReturn(List.of(
                OrganizationPresetFieldOptionBO.builder().id(1L).name("原作").build()));
        when(organizationPresetTagService.listPresetTagOptions(200L)).thenReturn(List.of(
                OrganizationPresetTagOptionBO.builder().id(2L).name("连载").color("blue").build()));
        when(baseTaskService.listEnabledOptionsWithFields(200L)).thenReturn(List.of(
                new BaseTaskOptionResultBO(3L, "翻译", "Languages", null, "初译", Status.ENABLED,
                        List.of(new TaskFormFieldBO("doc", "译稿", "file", true, List.of()))),
                new BaseTaskOptionResultBO(4L, "校对", "Check", null, "", Status.ENABLED, null)));

        List<OpenPresetFieldVO> fields = controller.listPresetFields(principal);
        assertThat(fields).containsExactly(new OpenPresetFieldVO(1L, "原作"));

        List<OpenPresetTagVO> tags = controller.listPresetTags(principal);
        assertThat(tags).containsExactly(new OpenPresetTagVO(2L, "连载", "blue"));

        List<OpenBaseTaskOptionVO> tasks = controller.listBaseTasks(principal);
        assertThat(tasks).hasSize(2);
        assertThat(tasks.get(0).getSubmitFields()).hasSize(1);
        assertThat(tasks.get(1).getSubmitFields()).isEmpty();
    }
}
