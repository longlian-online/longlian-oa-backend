package online.longlian.app.service.auth.mfa;

import online.longlian.app.common.enumeration.NotificationType;
import online.longlian.app.common.util.MailUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MfaResetNotificationListenerTest {

    @Mock private MailUtil mailUtil;

    @Test
    void shouldSendEmailWhenConfiguredAndSwallowMailErrors() {
        MfaResetNotificationListener listener = new MfaResetNotificationListener(
                mailUtil, NotificationType.EMAIL, "no-reply@example.com", "白箱");

        listener.onMfaReset(new MfaResetNotificationEvent("u@example.com", "alice", "手机丢失"));
        ArgumentCaptor<MailUtil.SendParam> captor = ArgumentCaptor.forClass(MailUtil.SendParam.class);
        verify(mailUtil).send(captor.capture());
        assertThat(captor.getValue().receiver()).isEqualTo("u@example.com");
        assertThat(captor.getValue().title()).contains("白箱");
        assertThat(captor.getValue().content()).contains("手机丢失");

        doThrow(new RuntimeException("smtp down")).when(mailUtil).send(any());
        listener.onMfaReset(new MfaResetNotificationEvent("u@example.com", "alice", "测试容错"));
    }

    @Test
    void shouldSkipSendingWhenNoopOrMissingEmail() {
        MfaResetNotificationListener noop = new MfaResetNotificationListener(
                mailUtil, NotificationType.NOOP, "no-reply@example.com", "白箱");
        noop.onMfaReset(new MfaResetNotificationEvent("u@example.com", "alice", "原因"));

        MfaResetNotificationListener blankEmail = new MfaResetNotificationListener(
                mailUtil, NotificationType.EMAIL, "no-reply@example.com", "白箱");
        blankEmail.onMfaReset(new MfaResetNotificationEvent("", "alice", "原因"));

        verifyNoInteractions(mailUtil);
    }
}
