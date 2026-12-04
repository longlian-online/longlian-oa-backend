package online.longlian.app.controller.orgadmin;

import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.bo.organization.file.OrgFileEntriesResultBO;
import online.longlian.app.pojo.vo.orgadmin.OrgFileEntriesVO;
import online.longlian.app.usecase.orgfile.OrgFileService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrgFileControllerTest {

    @Mock
    private OrgFileService orgFileService;

    @Test
    void listShouldReturnEmptyEntriesWhenServiceReturnsNullEntries() {
        OrgFileController controller = new OrgFileController(orgFileService);
        when(orgFileService.list(any())).thenReturn(OrgFileEntriesResultBO.builder().entries(null).build());

        OrgFileEntriesVO vo = controller.list(new SessionContext(1L, 10L), null, null, null, null, null, null);
        assertThat(vo.getEntries()).isEmpty();
    }
}
