package online.longlian.app.infra.mail;

import online.longlian.app.common.util.MailUtil;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.web.util.HtmlUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class EmailNotificationServiceUnitTest {

    @Test
    void shouldEscapeDisplayNameWithoutExpandingItsPlaceholderLikeText() {
        MailUtil mailUtil = mock(MailUtil.class);
        String displayName = "龙联 <script>alert(\"OA\")</script> & '组' ${code} ${receiver}";
        EmailNotificationService service = new EmailNotificationService(
                mailUtil,
                new DefaultResourceLoader(),
                "sender@example.com",
                displayName,
                "classpath:templates/verify-code.html");

        service.send("receiver@example.com", "123456");

        ArgumentCaptor<MailUtil.SendParam> captor = ArgumentCaptor.forClass(MailUtil.SendParam.class);
        verify(mailUtil).send(captor.capture());
        assertThat(captor.getValue().content())
                .contains(HtmlUtils.htmlEscape(displayName))
                .doesNotContain(displayName);
    }

    @Test
    void shouldThrowWhenTemplateMissing() {
        org.springframework.core.io.ResourceLoader loader = org.mockito.Mockito.mock(org.springframework.core.io.ResourceLoader.class);
        org.springframework.core.io.Resource missing = org.mockito.Mockito.mock(org.springframework.core.io.Resource.class);
        org.mockito.Mockito.when(missing.exists()).thenReturn(false);
        org.mockito.Mockito.when(loader.getResource("classpath:missing.html")).thenReturn(missing);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new EmailNotificationService(
                org.mockito.Mockito.mock(MailUtil.class), loader, "no-reply@example.com", "LongLian", "classpath:missing.html"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("加载邮件HTML模板失败");
    }
}
