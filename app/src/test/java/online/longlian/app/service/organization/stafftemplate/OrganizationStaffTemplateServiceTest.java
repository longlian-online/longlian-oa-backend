package online.longlian.app.service.organization.stafftemplate;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.OrganizationStaffTemplateMapper;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.organization.stafftemplate.OrganizationStaffTemplateCreateParamsBO;
import online.longlian.app.pojo.bo.organization.stafftemplate.OrganizationStaffTemplateListParamsBO;
import online.longlian.app.pojo.bo.organization.stafftemplate.OrganizationStaffTemplateResultBO;
import online.longlian.app.pojo.bo.organization.stafftemplate.OrganizationStaffTemplateUpdateParamsBO;
import online.longlian.app.pojo.entity.OrganizationStaffTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrganizationStaffTemplateServiceTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-04T00:00:00Z"), ZoneOffset.UTC);
    private static final LocalDateTime NOW = LocalDateTime.now(FIXED_CLOCK);

    @Mock
    private OrganizationStaffTemplateMapper mapper;

    private OrganizationStaffTemplateService service;

    @BeforeEach
    void setUp() {
        service = new OrganizationStaffTemplateService(mapper, FIXED_CLOCK);
    }

    @Test
    void shouldListTemplatesWithPagination() {
        Page<OrganizationStaffTemplate> pageResult = new Page<>(1, 10, 1);
        pageResult.setRecords(List.of(sampleEntity(10L, 1L, "默认模板", (byte) 1)));
        when(mapper.selectPageByOrg(any(), eq(1L), eq("默认"), eq(SortDirection.DESC))).thenReturn(pageResult);

        PageResultBO<OrganizationStaffTemplateResultBO> result = service.listTemplates(
                OrganizationStaffTemplateListParamsBO.builder()
                        .orgId(1L).keyword("默认").orderDir(SortDirection.DESC)
                        .page(new PageParamsBO(1, 10)).build());

        assertThat(result.getTotal()).isEqualTo(1L);
        assertThat(result.getList()).hasSize(1);
        assertThat(result.getList().get(0).getIsDefault()).isTrue();
    }

    @Test
    void shouldAutoSetDefaultWhenCreatingFirstTemplate() {
        when(mapper.countByOrgId(1L)).thenReturn(0L);
        when(mapper.existsByOrgIdAndName(1L, "标准模板", null)).thenReturn(false);

        OrganizationStaffTemplateResultBO result = service.createTemplate(
                OrganizationStaffTemplateCreateParamsBO.builder()
                        .orgId(1L).creatorId(9L).name("  标准模板  ")
                        .itemTemplate("{taskName}：{members}")
                        .isDefault(false)
                        .build());

        ArgumentCaptor<OrganizationStaffTemplate> captor = ArgumentCaptor.forClass(OrganizationStaffTemplate.class);
        verify(mapper).insert(captor.capture());
        verify(mapper, never()).clearDefaultByOrgId(any(), any());
        assertThat(captor.getValue().getName()).isEqualTo("标准模板");
        assertThat(captor.getValue().getGroupMode()).isEqualTo("BY_TASK_NAME");
        assertThat(captor.getValue().getNameSource()).isEqualTo("STAFF_NAME_FALLBACK_NICKNAME");
        assertThat(captor.getValue().getIncludeScope()).isEqualTo("ALL_CLAIMED");
        assertThat(captor.getValue().getMemberSeparator()).isEqualTo("、");
        assertThat(captor.getValue().getItemSeparator()).isEqualTo("\n\n");
        assertThat(captor.getValue().getIsDefault()).isEqualTo((byte) 1);
        assertThat(result.getIsDefault()).isTrue();
    }

    @Test
    void shouldClearOtherDefaultsWhenCreatingDefaultTemplate() {
        when(mapper.countByOrgId(1L)).thenReturn(2L);
        when(mapper.existsByOrgIdAndName(1L, "新默认", null)).thenReturn(false);

        service.createTemplate(OrganizationStaffTemplateCreateParamsBO.builder()
                .orgId(1L).creatorId(9L).name("新默认")
                .itemTemplate("{taskName}：{members}")
                .isDefault(true)
                .build());

        verify(mapper).clearDefaultByOrgId(1L, NOW);
        verify(mapper).insert(any(OrganizationStaffTemplate.class));
    }

    @Test
    void shouldRejectWhenOrgTemplateCountReachesLimit() {
        when(mapper.countByOrgId(1L)).thenReturn(50L);

        assertThatThrownBy(() -> service.createTemplate(OrganizationStaffTemplateCreateParamsBO.builder()
                .orgId(1L).creatorId(9L).name("超出上限").itemTemplate("{taskName}").build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.OPERATION_FAIL.getCode());
    }

    @Test
    void shouldRejectDuplicateTemplateName() {
        when(mapper.countByOrgId(1L)).thenReturn(1L);
        when(mapper.existsByOrgIdAndName(1L, "重名", null)).thenReturn(true);

        assertThatThrownBy(() -> service.createTemplate(OrganizationStaffTemplateCreateParamsBO.builder()
                .orgId(1L).creatorId(9L).name("重名").itemTemplate("{taskName}").build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.OPERATION_FAIL.getCode());
    }

    @ParameterizedTest
    @CsvSource({
            "INVALID_GROUP, STAFF_NAME_FALLBACK_NICKNAME, ALL_CLAIMED",
            "BY_TASK_NAME, INVALID_SOURCE, ALL_CLAIMED",
            "BY_TASK_NAME, NICKNAME_ONLY, INVALID_SCOPE"
    })
    void shouldRejectInvalidEnumValues(String groupMode, String nameSource, String includeScope) {
        assertThatThrownBy(() -> service.createTemplate(OrganizationStaffTemplateCreateParamsBO.builder()
                .orgId(1L).creatorId(9L).name("模板")
                .groupMode(groupMode).nameSource(nameSource).includeScope(includeScope)
                .itemTemplate("{taskName}").build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());
    }

    @Test
    void shouldRejectBlankItemTemplate() {
        assertThatThrownBy(() -> service.createTemplate(OrganizationStaffTemplateCreateParamsBO.builder()
                .orgId(1L).creatorId(9L).name("模板").itemTemplate("   ").build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());
    }

    @Test
    void shouldUpdateTemplateAndSwitchDefault() {
        OrganizationStaffTemplate existing = sampleEntity(10L, 1L, "旧名称", (byte) 0);
        when(mapper.selectById(10L)).thenReturn(existing);
        when(mapper.existsByOrgIdAndName(1L, "新名称", 10L)).thenReturn(false);

        service.updateTemplate(OrganizationStaffTemplateUpdateParamsBO.builder()
                .templateId(10L).orgId(1L).name("新名称")
                .itemTemplate("{stage}：{members}")
                .groupMode("BY_STAGE").isDefault(true).priority(5)
                .build());

        verify(mapper).clearDefaultByOrgId(1L, NOW);
        ArgumentCaptor<OrganizationStaffTemplate> captor = ArgumentCaptor.forClass(OrganizationStaffTemplate.class);
        verify(mapper).updateTemplate(captor.capture());
        assertThat(captor.getValue().getName()).isEqualTo("新名称");
        assertThat(captor.getValue().getGroupMode()).isEqualTo("BY_STAGE");
        assertThat(captor.getValue().getIsDefault()).isEqualTo((byte) 1);
        assertThat(captor.getValue().getPriority()).isEqualTo(5);
    }

    @Test
    void shouldRejectCrossOrgAccess() {
        when(mapper.selectById(10L)).thenReturn(sampleEntity(10L, 2L, "他组模板", (byte) 0));

        assertThatThrownBy(() -> service.getTemplate(1L, 10L))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());
    }

    @Test
    void shouldRejectMissingTemplate() {
        when(mapper.selectById(99L)).thenReturn(null);

        assertThatThrownBy(() -> service.deleteTemplate(1L, 99L))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());
    }

    @Test
    void shouldSetDefaultTemplateAtomically() {
        when(mapper.selectById(10L)).thenReturn(sampleEntity(10L, 1L, "模板A", (byte) 0));

        service.setDefaultTemplate(1L, 10L);

        verify(mapper).clearDefaultByOrgId(1L, NOW);
        verify(mapper).setDefaultById(10L, NOW);
    }

    @Test
    void shouldDeleteOwnedTemplate() {
        when(mapper.selectById(10L)).thenReturn(sampleEntity(10L, 1L, "模板A", (byte) 0));

        service.deleteTemplate(1L, 10L);

        verify(mapper).deleteById(10L);
    }

    @Test
    void shouldRejectDuplicateNameOnUpdateAndOverlongFields() {
        OrganizationStaffTemplate existing = sampleEntity(10L, 1L, "旧名称", (byte) 0);
        when(mapper.selectById(10L)).thenReturn(existing);
        when(mapper.existsByOrgIdAndName(1L, "重复名", 10L)).thenReturn(true);

        assertThatThrownBy(() -> service.updateTemplate(OrganizationStaffTemplateUpdateParamsBO.builder()
                .templateId(10L).orgId(1L).name("重复名").itemTemplate("{taskName}").build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.OPERATION_FAIL.getCode());

        assertThatThrownBy(() -> service.createTemplate(OrganizationStaffTemplateCreateParamsBO.builder()
                .orgId(1L).creatorId(9L).name("   ").itemTemplate("{taskName}").build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());

        assertThatThrownBy(() -> service.createTemplate(OrganizationStaffTemplateCreateParamsBO.builder()
                .orgId(1L).creatorId(9L).name("名".repeat(51)).itemTemplate("{taskName}").build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());

        assertThatThrownBy(() -> service.createTemplate(OrganizationStaffTemplateCreateParamsBO.builder()
                .orgId(1L).creatorId(9L).name("模板").itemTemplate("x".repeat(501)).build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());

        assertThatThrownBy(() -> service.createTemplate(OrganizationStaffTemplateCreateParamsBO.builder()
                .orgId(1L).creatorId(9L).name("模板").description("d".repeat(201)).itemTemplate("{taskName}").build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());

        assertThatThrownBy(() -> service.createTemplate(OrganizationStaffTemplateCreateParamsBO.builder()
                .orgId(1L).creatorId(9L).name("模板").memberSeparator(",".repeat(33)).itemTemplate("{taskName}").build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());
    }

    @Test
    void shouldSupportListDtoEqualityAndGetAndListOrgTemplates() {
        var dto1 = new online.longlian.app.pojo.dto.orgadmin.OrganizationStaffTemplateListDTO();
        dto1.setKeyword("k");
        var dto2 = new online.longlian.app.pojo.dto.orgadmin.OrganizationStaffTemplateListDTO();
        dto2.setKeyword("k");
        assertThat(dto1).isEqualTo(dto2);
        assertThat(dto1.canEqual(dto2)).isTrue();
        assertThat(dto1.canEqual("other")).isFalse();

        OrganizationStaffTemplate entity = sampleEntity(10L, 1L, "模板A", (byte) 1);
        when(mapper.selectById(10L)).thenReturn(entity);
        when(mapper.selectListByOrgOrdered(1L)).thenReturn(List.of(entity));

        assertThat(service.getTemplate(1L, 10L).getName()).isEqualTo("模板A");
        assertThat(service.listOrgTemplates(1L)).hasSize(1);
    }

    private OrganizationStaffTemplate sampleEntity(Long id, Long orgId, String name, byte isDefault) {
        return OrganizationStaffTemplate.builder()
                .id(id).orgId(orgId).name(name).description("")
                .groupMode("BY_TASK_NAME").nameSource("STAFF_NAME_FALLBACK_NICKNAME")
                .includeScope("ALL_CLAIMED").headerTemplate("")
                .itemTemplate("{taskName}：{members}").footerTemplate("")
                .memberSeparator("、").itemSeparator("\n\n")
                .isDefault(isDefault).priority(0).creatorId(1L)
                .createdAt(NOW).updatedAt(NOW)
                .build();
    }
}
