package online.longlian.app.service.organization.site;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.OrganizationSiteMapper;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteCreateParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteDeleteParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteListParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteResultBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteStatusParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteUpdateParamsBO;
import online.longlian.app.pojo.entity.OrganizationSite;
import online.longlian.common.enumeration.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrganizationSiteServiceTest {

    @Mock
    private OrganizationSiteMapper organizationSiteMapper;

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-07T00:00:00Z"), ZoneOffset.UTC);
    private OrganizationSiteService service;

    @BeforeEach
    void setUp() {
        service = new OrganizationSiteService(organizationSiteMapper, clock);
    }

    @Test
    void shouldListAdminSitesEnabledSitesAndGroupNames() {
        LocalDateTime now = LocalDateTime.now(clock);
        OrganizationSite site = OrganizationSite.builder()
                .id(11L)
                .orgId(10L)
                .name("ParaTranz")
                .url("https://paratranz.cn")
                .groupName("协作工具")
                .icon("Languages")
                .description("词条工作台")
                .resident(true)
                .priority(50)
                .status(Status.ENABLED)
                .createdAt(now)
                .updatedAt(now)
                .build();

        Page<OrganizationSite> mockPage = new Page<>(1, 20, 1);
        mockPage.setRecords(List.of(site));
        when(organizationSiteMapper.selectAdminPage(any(), eq(10L), eq("Para"))).thenReturn(mockPage);

        PageResultBO<OrganizationSiteResultBO> adminResult = service.listAdminSites(
                OrganizationSiteListParamsBO.builder()
                        .orgId(10L)
                        .keyword("Para")
                        .page(new PageParamsBO(1, 20))
                        .build());
        assertThat(adminResult.getTotal()).isEqualTo(1L);
        assertThat(adminResult.getList()).hasSize(1);
        assertThat(adminResult.getList().get(0).getName()).isEqualTo("ParaTranz");
        assertThat(adminResult.getList().get(0).getResident()).isTrue();

        OrganizationSite nonResident = OrganizationSite.builder()
                .id(12L)
                .orgId(10L)
                .name("Wiki")
                .url("http://wiki.example.org")
                .resident(null)
                .priority(0)
                .status(Status.ENABLED)
                .build();
        when(organizationSiteMapper.selectEnabledByOrgId(10L)).thenReturn(List.of(site, nonResident));
        List<OrganizationSiteResultBO> enabled = service.listEnabledSites(10L);
        assertThat(enabled).hasSize(2);
        assertThat(enabled.get(1).getResident()).isFalse();

        when(organizationSiteMapper.selectDistinctGroupsByOrgId(10L)).thenReturn(List.of("协作工具", "发布阵地"));
        assertThat(service.listGroupNames(10L)).containsExactly("协作工具", "发布阵地");
    }

    @Test
    void shouldCreateSiteWithNormalizedFieldsAndDefaults() {
        service.createSite(OrganizationSiteCreateParamsBO.builder()
                .orgId(10L)
                .creatorId(99L)
                .name("  生肉网盘  ")
                .url("  HTTPS://pan.example.org/files  ")
                .groupName("  ")
                .icon("  ")
                .description("   ")
                .resident(null)
                .priority(null)
                .build());

        ArgumentCaptor<OrganizationSite> captor = ArgumentCaptor.forClass(OrganizationSite.class);
        verify(organizationSiteMapper).insert(captor.capture());
        OrganizationSite saved = captor.getValue();
        assertThat(saved.getOrgId()).isEqualTo(10L);
        assertThat(saved.getCreatorId()).isEqualTo(99L);
        assertThat(saved.getName()).isEqualTo("生肉网盘");
        assertThat(saved.getUrl()).isEqualTo("HTTPS://pan.example.org/files");
        assertThat(saved.getGroupName()).isNull();
        assertThat(saved.getIcon()).isNull();
        assertThat(saved.getDescription()).isNull();
        assertThat(saved.getResident()).isFalse();
        assertThat(saved.getPriority()).isZero();
        assertThat(saved.getStatus()).isEqualTo(Status.ENABLED);
    }

    @Test
    void shouldUpdateChangeStatusAndDeleteOwnedSite() {
        OrganizationSite existing = OrganizationSite.builder().id(20L).orgId(10L).build();
        when(organizationSiteMapper.selectById(20L)).thenReturn(existing);

        service.updateSite(OrganizationSiteUpdateParamsBO.builder()
                .siteId(20L)
                .orgId(10L)
                .name("  手册  ")
                .url("http://wiki.example.org")
                .groupName(" 手册与社群 ")
                .icon("BookOpen")
                .description(" 新人指南 ")
                .resident(true)
                .priority(80)
                .build());

        verify(organizationSiteMapper).updateSiteFields(
                20L,
                "手册",
                "http://wiki.example.org",
                "手册与社群",
                "BookOpen",
                "新人指南",
                true,
                80,
                LocalDateTime.now(clock));

        service.changeSiteStatus(OrganizationSiteStatusParamsBO.builder()
                .siteId(20L)
                .orgId(10L)
                .status(Status.DISABLED)
                .build());
        verify(organizationSiteMapper).updateSiteStatus(20L, Status.DISABLED, LocalDateTime.now(clock));

        service.deleteSite(OrganizationSiteDeleteParamsBO.builder().siteId(20L).orgId(10L).build());
        verify(organizationSiteMapper).deleteById(20L);
    }

    @Test
    void shouldRejectMissingOrCrossOrgSiteOperations() {
        when(organizationSiteMapper.selectById(404L)).thenReturn(null);
        assertThatThrownBy(() -> service.deleteSite(
                OrganizationSiteDeleteParamsBO.builder().siteId(404L).orgId(10L).build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());

        when(organizationSiteMapper.selectById(30L))
                .thenReturn(OrganizationSite.builder().id(30L).orgId(20L).build());
        assertThatThrownBy(() -> service.changeSiteStatus(
                OrganizationSiteStatusParamsBO.builder().siteId(30L).orgId(10L).status(Status.DISABLED).build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "   ",
            "javascript:alert(1)",
            "data:text/html,<h1>x</h1>",
            "ftp://files.example.org",
            "https://",
            "http:///only-path",
            "https://bad host.example.org",
            "https://example.org/\u0007",
            "https://[invalid-ipv6"
    })
    void shouldRejectInvalidUrls(String invalidUrl) {
        assertThatThrownBy(() -> service.createSite(OrganizationSiteCreateParamsBO.builder()
                .orgId(10L)
                .creatorId(1L)
                .name("测试站点")
                .url(invalidUrl)
                .build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());
    }

    @Test
    void shouldRejectNullOrTooLongFieldsAndInvalidIconNames() {
        assertThatThrownBy(() -> service.createSite(OrganizationSiteCreateParamsBO.builder()
                .orgId(10L).creatorId(1L).name(null).url("https://example.org").build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        assertThatThrownBy(() -> service.createSite(OrganizationSiteCreateParamsBO.builder()
                .orgId(10L).creatorId(1L).name("   ").url("https://example.org").build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        assertThatThrownBy(() -> service.createSite(OrganizationSiteCreateParamsBO.builder()
                .orgId(10L).creatorId(1L).name("名".repeat(51)).url("https://example.org").build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        assertThatThrownBy(() -> service.createSite(OrganizationSiteCreateParamsBO.builder()
                .orgId(10L).creatorId(1L).name("站点").url(null).build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        assertThatThrownBy(() -> service.createSite(OrganizationSiteCreateParamsBO.builder()
                .orgId(10L).creatorId(1L).name("站点").url("https://example.org/" + "a".repeat(500)).build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        assertThatThrownBy(() -> service.createSite(OrganizationSiteCreateParamsBO.builder()
                .orgId(10L).creatorId(1L).name("站点").url("https://example.org").groupName("组".repeat(33)).build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        assertThatThrownBy(() -> service.createSite(OrganizationSiteCreateParamsBO.builder()
                .orgId(10L).creatorId(1L).name("站点").url("https://example.org").description("说".repeat(201)).build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        assertThatThrownBy(() -> service.createSite(OrganizationSiteCreateParamsBO.builder()
                .orgId(10L).creatorId(1L).name("站点").url("https://example.org").icon("globe-lower").build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        assertThatThrownBy(() -> service.createSite(OrganizationSiteCreateParamsBO.builder()
                .orgId(10L).creatorId(1L).name("站点").url("https://example.org").icon("A" + "b".repeat(64)).build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        online.longlian.app.pojo.dto.orgadmin.OrganizationSiteListDTO dtoA =
                new online.longlian.app.pojo.dto.orgadmin.OrganizationSiteListDTO();
        dtoA.setKeyword("test");
        online.longlian.app.pojo.dto.orgadmin.OrganizationSiteListDTO dtoB =
                new online.longlian.app.pojo.dto.orgadmin.OrganizationSiteListDTO();
        dtoB.setKeyword("test");
        assertThat(dtoA).isEqualTo(dtoB);
        assertThat(dtoA.canEqual("other")).isFalse();
    }
}
