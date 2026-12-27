package online.longlian.app.infra.mail;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.web.util.HtmlUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EmailNotificationServiceUnitTest {

    @Test
    void shouldEscapeDisplayNameWithoutExpandingItsPlaceholderLikeText() {
        SmtpMailClient mailClient = mock(SmtpMailClient.class);
        String displayName = "白箱 <script>alert(\"XSS\")</script> & '组' ${code} ${receiver}";
        EmailNotificationService service = new EmailNotificationService(
                mailClient,
                new DefaultResourceLoader(),
                "sender@example.com",
                displayName,
                "classpath:templates/verify-code.html");

        service.send("receiver@example.com", "123456");

        assertThat(service.getType()).isEqualTo(online.longlian.app.common.enumeration.NotificationType.EMAIL);

        ArgumentCaptor<MailMessage> captor = ArgumentCaptor.forClass(MailMessage.class);
        verify(mailClient).send(captor.capture());
        assertThat(captor.getValue().to()).containsExactly("receiver@example.com");
        assertThat(captor.getValue().htmlBody())
                .contains(HtmlUtils.htmlEscape(displayName))
                .doesNotContain(displayName);
    }

    @Test
    void shouldThrowWhenTemplateMissing() {
        ResourceLoader loader = mock(ResourceLoader.class);
        Resource missing = mock(Resource.class);
        when(missing.exists()).thenReturn(false);
        when(loader.getResource("classpath:missing.html")).thenReturn(missing);

        assertThatThrownBy(() -> new EmailNotificationService(
                mock(SmtpMailClient.class), loader, "no-reply@example.com", "白箱", "classpath:missing.html"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("加载邮件HTML模板失败");
    }
}
