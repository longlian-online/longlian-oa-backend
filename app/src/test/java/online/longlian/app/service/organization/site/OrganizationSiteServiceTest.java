package online.longlian.app.service.organization.site;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.mapper.OrganizationMapper;
import online.longlian.app.mapper.OrganizationSiteGroupMapper;
import online.longlian.app.mapper.OrganizationSiteMapper;
import online.longlian.app.mapper.OrganizationSiteMapper.GroupSiteCountRow;
import online.longlian.app.mapper.OrganizationSiteMapper.SiteWithGroupRow;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.common.ResourceBindParamsBO;
import online.longlian.app.pojo.bo.common.ResourceReadUrlGetResultBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteCreateParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteDeleteParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteGroupCreateParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteGroupDeleteParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteGroupResultBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteGroupUpdateParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteListParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteResultBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteStatusParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteUpdateParamsBO;
import online.longlian.app.pojo.entity.Organization;
import online.longlian.app.pojo.entity.OrganizationSite;
import online.longlian.app.pojo.entity.OrganizationSiteGroup;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrganizationSiteServiceTest {

    @Mock
    private OrganizationSiteMapper organizationSiteMapper;

    @Mock
    private OrganizationSiteGroupMapper organizationSiteGroupMapper;

    @Mock
    private OrganizationMapper organizationMapper;

    @Mock
    private ResourceService resourceService;

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-07T00:00:00Z"), ZoneOffset.UTC);
    private OrganizationSiteService service;

    @BeforeEach
    void setUp() {
        service = new OrganizationSiteService(
                organizationSiteMapper,
                organizationSiteGroupMapper,
                organizationMapper,
                resourceService,
                clock);
    }

    @Test
    void shouldListAdminSitesEnabledSitesAndSiteGroups() {
        LocalDateTime now = LocalDateTime.now(clock);
        SiteWithGroupRow row = SiteWithGroupRow.builder()
                .id(11L)
                .orgId(10L)
                .groupId(101L)
                .groupName("协作工具")
                .groupPriority(100)
                .name("ParaTranz")
                .url("https://paratranz.cn")
                .icon("Languages")
                .description("词条工作台")
                .priority(50)
                .status(Status.ENABLED)
                .createdAt(now)
                .updatedAt(now)
                .build();

        Page<SiteWithGroupRow> mockPage = new Page<>(1, 20, 1);
        mockPage.setRecords(List.of(row));
        when(organizationSiteMapper.selectAdminPage(any(), eq(10L), eq("Para"))).thenReturn(mockPage);

        PageResultBO<OrganizationSiteResultBO> adminResult = service.listAdminSites(
                OrganizationSiteListParamsBO.builder()
                        .orgId(10L)
                        .keyword("  Para  ")
                        .page(new PageParamsBO(1, 20))
                        .build());
        assertThat(adminResult.getTotal()).isEqualTo(1L);
        assertThat(adminResult.getList()).hasSize(1);
        assertThat(adminResult.getList().get(0).getName()).isEqualTo("ParaTranz");
        assertThat(adminResult.getList().get(0).getGroupId()).isEqualTo(101L);
        assertThat(adminResult.getList().get(0).getGroupName()).isEqualTo("协作工具");
        assertThat(adminResult.getList().get(0).getGroupPriority()).isEqualTo(100);

        Page<SiteWithGroupRow> emptyPage = new Page<>(1, 20, 0);
        emptyPage.setRecords(null);
        when(organizationSiteMapper.selectAdminPage(any(), eq(10L), isNull())).thenReturn(emptyPage);
        PageResultBO<OrganizationSiteResultBO> emptyAdmin = service.listAdminSites(
                OrganizationSiteListParamsBO.builder()
                        .orgId(10L)
                        .keyword("   ")
                        .page(new PageParamsBO(1, 20))
                        .build());
        assertThat(emptyAdmin.getList()).isEmpty();

        SiteWithGroupRow ungrouped = SiteWithGroupRow.builder()
                .id(12L)
                .orgId(10L)
                .name("Wiki")
                .url("http://wiki.example.org")
                .iconFileId(0L)
                .priority(0)
                .status(Status.ENABLED)
                .build();
        when(organizationMapper.isSiteNavigationEnabled(10L)).thenReturn(true);
        when(organizationSiteMapper.selectEnabledByOrgId(10L)).thenReturn(List.of(row, ungrouped));
        List<OrganizationSiteResultBO> enabled = service.listEnabledSites(10L);
        assertThat(enabled).hasSize(2);
        assertThat(enabled.get(1).getGroupId()).isNull();

        when(organizationSiteGroupMapper.selectByOrgId(10L)).thenReturn(List.of());
        assertThat(service.listSiteGroups(10L)).isEmpty();

        OrganizationSiteGroup g1 = OrganizationSiteGroup.builder()
                .id(101L).orgId(10L).name("协作工具").priority(100).createdAt(now).updatedAt(now).build();
        OrganizationSiteGroup g2 = OrganizationSiteGroup.builder()
                .id(102L).orgId(10L).name("发布阵地").priority(80).createdAt(now).updatedAt(now).build();
        when(organizationSiteGroupMapper.selectByOrgId(10L)).thenReturn(List.of(g1, g2));
        when(organizationSiteMapper.countSitesByOrgId(10L))
                .thenReturn(List.of(new GroupSiteCountRow(101L, 3L)));
        List<OrganizationSiteGroupResultBO> groups = service.listSiteGroups(10L);
        assertThat(groups).hasSize(2);
        assertThat(groups.get(0).getSiteCount()).isEqualTo(3L);
        assertThat(groups.get(1).getSiteCount()).isZero();
    }

    @Test
    void shouldCreateUpdateAndDeleteSiteGroupsWithValidation() {
        service.createSiteGroup(OrganizationSiteGroupCreateParamsBO.builder()
                .orgId(10L)
                .creatorId(99L)
                .name("  协作工具  ")
                .priority(null)
                .build());
        ArgumentCaptor<OrganizationSiteGroup> groupCaptor = ArgumentCaptor.forClass(OrganizationSiteGroup.class);
        verify(organizationSiteGroupMapper).insert(groupCaptor.capture());
        assertThat(groupCaptor.getValue().getName()).isEqualTo("协作工具");
        assertThat(groupCaptor.getValue().getPriority()).isZero();

        service.createSiteGroup(OrganizationSiteGroupCreateParamsBO.builder()
                .orgId(10L)
                .creatorId(99L)
                .name("发布阵地")
                .priority(80)
                .build());

        when(organizationSiteGroupMapper.existsByName(10L, "重复分组", null)).thenReturn(true);
        assertThatThrownBy(() -> service.createSiteGroup(OrganizationSiteGroupCreateParamsBO.builder()
                .orgId(10L).creatorId(99L).name("重复分组").build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        for (String invalidGroupName : new String[]{"", "   ", "其他", "组".repeat(33)}) {
            assertThatThrownBy(() -> service.createSiteGroup(OrganizationSiteGroupCreateParamsBO.builder()
                    .orgId(10L).creatorId(99L).name(invalidGroupName).build()))
                    .isInstanceOf(AppException.class)
                    .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());
        }
        assertThatThrownBy(() -> service.createSiteGroup(OrganizationSiteGroupCreateParamsBO.builder()
                .orgId(10L).creatorId(99L).name(null).build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        OrganizationSiteGroup existingGroup = OrganizationSiteGroup.builder().id(101L).orgId(10L).name("旧名").priority(50).build();
        when(organizationSiteGroupMapper.selectById(101L)).thenReturn(existingGroup);
        service.updateSiteGroup(OrganizationSiteGroupUpdateParamsBO.builder()
                .groupId(101L)
                .orgId(10L)
                .name("  新名  ")
                .priority(90)
                .build());
        verify(organizationSiteGroupMapper).updateGroupFields(101L, "新名", 90, LocalDateTime.now(clock));

        when(organizationSiteGroupMapper.existsByName(10L, "已占用", 101L)).thenReturn(true);
        assertThatThrownBy(() -> service.updateSiteGroup(OrganizationSiteGroupUpdateParamsBO.builder()
                .groupId(101L).orgId(10L).name("已占用").build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        service.deleteSiteGroup(OrganizationSiteGroupDeleteParamsBO.builder().groupId(101L).orgId(10L).build());
        verify(organizationSiteMapper).clearGroupId(10L, 101L, LocalDateTime.now(clock));
        verify(organizationSiteGroupMapper).deleteById(101L);

        when(organizationSiteGroupMapper.selectById(404L)).thenReturn(null);
        assertThatThrownBy(() -> service.deleteSiteGroup(
                OrganizationSiteGroupDeleteParamsBO.builder().groupId(404L).orgId(10L).build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());

        when(organizationSiteGroupMapper.selectById(202L))
                .thenReturn(OrganizationSiteGroup.builder().id(202L).orgId(20L).build());
        assertThatThrownBy(() -> service.deleteSiteGroup(
                OrganizationSiteGroupDeleteParamsBO.builder().groupId(202L).orgId(10L).build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());
    }

    @Test
    void shouldCreateSiteWithNormalizedFieldsAndDefaults() {
        service.createSite(OrganizationSiteCreateParamsBO.builder()
                .orgId(10L)
                .creatorId(99L)
                .groupId(null)
                .name("  生肉网盘  ")
                .url("  HTTPS://pan.example.org/files  ")
                .icon("  ")
                .description("   ")
                .priority(null)
                .build());

        ArgumentCaptor<OrganizationSite> captor = ArgumentCaptor.forClass(OrganizationSite.class);
        verify(organizationSiteMapper).insert(captor.capture());
        OrganizationSite saved = captor.getValue();
        assertThat(saved.getOrgId()).isEqualTo(10L);
        assertThat(saved.getCreatorId()).isEqualTo(99L);
        assertThat(saved.getGroupId()).isNull();
        assertThat(saved.getName()).isEqualTo("生肉网盘");
        assertThat(saved.getUrl()).isEqualTo("HTTPS://pan.example.org/files");
        assertThat(saved.getIcon()).isNull();
        assertThat(saved.getDescription()).isNull();
        assertThat(saved.getPriority()).isZero();
        assertThat(saved.getStatus()).isEqualTo(Status.ENABLED);
    }

    @Test
    void shouldUpdateChangeStatusAndDeleteOwnedSite() {
        OrganizationSite existing = OrganizationSite.builder().id(20L).orgId(10L).build();
        when(organizationSiteMapper.selectById(20L)).thenReturn(existing);
        when(organizationSiteGroupMapper.selectById(101L))
                .thenReturn(OrganizationSiteGroup.builder().id(101L).orgId(10L).name("手册与社群").build());

        service.updateSite(OrganizationSiteUpdateParamsBO.builder()
                .siteId(20L)
                .orgId(10L)
                .operatorId(99L)
                .groupId(101L)
                .name("  手册  ")
                .url("http://wiki.example.org")
                .icon("BookOpen")
                .description(" 新人指南 ")
                .priority(80)
                .build());

        verify(organizationSiteMapper).updateSiteFields(
                20L,
                101L,
                "手册",
                "http://wiki.example.org",
                "BookOpen",
                null,
                "新人指南",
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
    void shouldRejectMissingOrCrossOrgSiteAndGroupReferences() {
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

        assertThatThrownBy(() -> service.createSite(OrganizationSiteCreateParamsBO.builder()
                .orgId(10L).creatorId(1L).groupId(0L).name("站点").url("https://example.org").build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        when(organizationSiteGroupMapper.selectById(301L))
                .thenReturn(OrganizationSiteGroup.builder().id(301L).orgId(20L).build());
        assertThatThrownBy(() -> service.createSite(OrganizationSiteCreateParamsBO.builder()
                .orgId(10L).creatorId(1L).groupId(301L).name("站点").url("https://example.org").build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "   ",
            "/relative-only",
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

    @Test
    void shouldBindAndResolveCustomIconFileId() {
        doAnswer(invocation -> {
            OrganizationSite inserted = invocation.getArgument(0);
            inserted.setId(501L);
            return 1;
        }).when(organizationSiteMapper).insert(any(OrganizationSite.class));

        service.createSite(OrganizationSiteCreateParamsBO.builder()
                .orgId(10L)
                .creatorId(99L)
                .name("B站")
                .url("https://www.bilibili.com")
                .iconFileId(8801L)
                .priority(10)
                .build());

        verify(resourceService).bindBizResource(ResourceBindParamsBO.builder()
                .resourceId(8801L)
                .bizType(OrganizationSiteService.SITE_ICON_BIZ_TYPE)
                .bizId(501L)
                .creatorId(99L)
                .orgId(10L)
                .build());

        SiteWithGroupRow siteWithCustomIcon = SiteWithGroupRow.builder()
                .id(501L)
                .orgId(10L)
                .name("B站")
                .url("https://www.bilibili.com")
                .iconFileId(8801L)
                .priority(10)
                .status(Status.ENABLED)
                .build();
        when(organizationMapper.isSiteNavigationEnabled(10L)).thenReturn(true);
        when(organizationSiteMapper.selectEnabledByOrgId(10L)).thenReturn(List.of(siteWithCustomIcon));
        when(resourceService.getResourceReadUrls(List.of(8801L))).thenReturn(Map.of(
                8801L, new ResourceReadUrlGetResultBO("https://cdn.example.org/site_icon/8801.webp", 1024L, "8801.webp")));

        List<OrganizationSiteResultBO> results = service.listEnabledSites(10L);
        assertThat(results).hasSize(1);
        assertThat(results.get(0).getIconFileId()).isEqualTo(8801L);
        assertThat(results.get(0).getIconUrl())
                .isEqualTo("https://cdn.example.org/site_icon/8801.webp?eo-img.resize=w/128/h/128");
    }

    @Test
    void shouldHandleCustomIconKeepReplaceAndValidationOnUpdate() {
        OrganizationSite existing = OrganizationSite.builder()
                .id(601L)
                .orgId(10L)
                .iconFileId(9001L)
                .build();
        when(organizationSiteMapper.selectById(601L)).thenReturn(existing);

        service.updateSite(OrganizationSiteUpdateParamsBO.builder()
                .siteId(601L)
                .orgId(10L)
                .operatorId(99L)
                .name("B站")
                .url("https://www.bilibili.com")
                .iconFileId(9001L)
                .build());
        verify(resourceService, never()).bindBizResource(any());

        service.updateSite(OrganizationSiteUpdateParamsBO.builder()
                .siteId(601L)
                .orgId(10L)
                .operatorId(99L)
                .name("B站")
                .url("https://www.bilibili.com")
                .iconFileId(9002L)
                .build());
        verify(resourceService).bindBizResource(ResourceBindParamsBO.builder()
                .resourceId(9002L)
                .bizType(OrganizationSiteService.SITE_ICON_BIZ_TYPE)
                .bizId(601L)
                .creatorId(99L)
                .orgId(10L)
                .build());

        assertThatThrownBy(() -> service.createSite(OrganizationSiteCreateParamsBO.builder()
                .orgId(10L)
                .creatorId(99L)
                .name("冲突站点")
                .url("https://example.org")
                .icon("Globe")
                .iconFileId(9003L)
                .build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());

        assertThatThrownBy(() -> service.createSite(OrganizationSiteCreateParamsBO.builder()
                .orgId(10L)
                .creatorId(99L)
                .name("非法图标ID")
                .url("https://example.org")
                .iconFileId(0L)
                .build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());
    }

    @Test
    void shouldControlSiteNavigationToggleAndHidePlazaSitesWhenDisabled() {
        when(organizationMapper.isSiteNavigationEnabled(10L)).thenReturn(false);
        assertThat(service.isSiteNavigationEnabled(10L)).isFalse();
        assertThat(service.listEnabledSites(10L)).isEmpty();
        verify(organizationSiteMapper, never()).selectEnabledByOrgId(10L);

        when(organizationMapper.selectById(10L)).thenReturn(Organization.builder().id(10L).build());
        service.updateSiteNavigationEnabled(10L, false);
        verify(organizationMapper).updateSiteNavigationEnabled(10L, false, LocalDateTime.now(clock));

        when(organizationMapper.selectById(404L)).thenReturn(null);
        assertThatThrownBy(() -> service.updateSiteNavigationEnabled(404L, true))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());
    }
}
