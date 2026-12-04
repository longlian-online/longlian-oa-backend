package online.longlian.app.controller.admin;

import jakarta.servlet.http.HttpServletRequest;
import online.longlian.app.common.security.CurrentUserContext;
import online.longlian.app.service.auth.admin.AdminSessionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminSessionControllerTest {

    @Mock
    private AdminSessionService adminSessionService;
    @Mock
    private CurrentUserContext currentUserContext;

    @Test
    void shouldReturnEarlyWhenLogoutHeaderOrAdminIdMissing() {
        AdminSessionController controller = new AdminSessionController(adminSessionService, currentUserContext);
        HttpServletRequest req = mock(HttpServletRequest.class);

        when(req.getHeader("Authorization")).thenReturn(null);
        controller.logout(req);
        verifyNoInteractions(adminSessionService);

        when(req.getHeader("Authorization")).thenReturn("Bearer tok");
        when(currentUserContext.getAdminId()).thenReturn(null);
        controller.logout(req);
        verifyNoInteractions(adminSessionService);
    }
}
