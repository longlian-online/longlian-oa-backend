package online.longlian.app.service.admin.storage;

import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.pojo.bo.admin.AdminOrganizationIdentityBO;
import online.longlian.app.pojo.bo.admin.AdminOrganizationListParamsBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.service.admin.organization.OrganizationService;
import online.longlian.common.enumeration.Status;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StorageStatsServiceTest {

    @Mock
    private OrganizationService organizationService;
    @Mock
    private ResourceService resourceService;

    @Test
    void shouldHandleEmptyOrganizationsAndMissingUsageBuckets() {
        StorageStatsService service = new StorageStatsService(organizationService, resourceService);
        AdminOrganizationListParamsBO params = new AdminOrganizationListParamsBO(null, null, null, null);

        when(organizationService.pageIdentities(params)).thenReturn(new PageResultBO<>(List.of(), 0L));
        assertThat(service.list(params).getList()).isEmpty();

        when(organizationService.pageIdentities(params)).thenReturn(new PageResultBO<>(
                List.of(new AdminOrganizationIdentityBO(1L, "Org1", Status.ENABLED)), 1L));
        when(resourceService.summarizeUsage(List.of(1L))).thenReturn(List.of());
        var res = service.list(params);
        assertThat(res.getList()).hasSize(1);
        assertThat(res.getList().get(0).getOccupiedBytes()).isZero();
    }
}
