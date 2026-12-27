package online.longlian.app.infra.mail;

import jakarta.mail.Address;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import online.longlian.app.common.properties.SmtpMailProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SmtpMailClientTest {

    private RecordingBackend backend;
    private SmtpMailProperties properties;
    private SmtpSessionPool pool;
    private SmtpMailClient client;

    @BeforeEach
    void setUp() {
        backend = new RecordingBackend();
        properties = new SmtpMailProperties();
        pool = new SmtpSessionPool(backend, properties, Clock.systemUTC(), false);
        client = new SmtpMailClient(pool, properties);
    }

    @Test
    void shouldDeliverMultiToAndCcAndChunkWhenExceedingLimit() throws Exception {
        properties.setMaxRecipientsPerMail(2);
        MailMessage message = new MailMessage(
                "notify@example.com",
                "白箱",
                List.of("admin1@example.com", "admin2@example.com"),
                List.of("lead@example.com"),
                List.of(),
                "删除申请",
                "<p>请审核删除申请</p>");

        client.send(message);

        assertThat(backend.deliveries).hasSize(2);
        assertThat(backend.openedConnections).isEqualTo(1); // 两个分片复用同一条热连接
        assertThat(backend.deliveries.get(0).envelopeEmails)
                .containsExactly("admin1@example.com", "admin2@example.com");
        assertThat(backend.deliveries.get(1).envelopeEmails)
                .containsExactly("lead@example.com");

        MimeMessage firstMime = backend.deliveries.get(0).mimeMessage;
        InternetAddress fromAddr = (InternetAddress) firstMime.getFrom()[0];
        assertThat(fromAddr.getAddress()).isEqualTo("notify@example.com");
        assertThat(fromAddr.getPersonal()).isEqualTo("白箱");
        assertThat(firstMime.getSubject()).isEqualTo("删除申请");
        assertThat(firstMime.getRecipients(Message.RecipientType.TO))
                .extracting(Address::toString)
                .containsExactly("admin1@example.com", "admin2@example.com");
        assertThat(firstMime.getRecipients(Message.RecipientType.CC)).isNull();
        assertThat(firstMime.getDataHandler().getContentType()).containsIgnoringCase("text/html");
        assertThat(firstMime.getContent()).isEqualTo("<p>请审核删除申请</p>");

        MimeMessage secondMime = backend.deliveries.get(1).mimeMessage;
        assertThat(secondMime.getRecipients(Message.RecipientType.TO)).isNull();
        assertThat(secondMime.getRecipients(Message.RecipientType.CC))
                .extracting(Address::toString)
                .containsExactly("lead@example.com");
    }

    @Test
    void shouldUseUndisclosedRecipientsHeaderForPureBccWithoutSendingToSenderOrLeakingBccHeader() throws Exception {
        MailMessage bccMessage = MailMessage.ofBcc(
                "notify@example.com",
                null,
                List.of("m1@example.com", "m2@example.com"),
                "全员通知",
                "<p>公告内容</p>");

        client.send(bccMessage);

        assertThat(backend.deliveries).singleElement().satisfies(delivery -> {
            assertThat(delivery.envelopeEmails).containsExactly("m1@example.com", "m2@example.com");
            assertThat(delivery.envelopeEmails).doesNotContain("notify@example.com");
        });

        MimeMessage raw = backend.deliveries.get(0).mimeMessage;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        raw.writeTo(out);
        String serialized = out.toString(StandardCharsets.UTF_8);
        assertThat(serialized).contains("To: undisclosed-recipients:;");
        assertThat(serialized).doesNotContain("m1@example.com").doesNotContain("m2@example.com");

        // 非池化回退模式下发送纯 BCC 不注入 undisclosed-recipients 空组地址
        org.springframework.mail.javamail.JavaMailSender mockSender =
                org.mockito.Mockito.mock(org.springframework.mail.javamail.JavaMailSender.class);
        MimeMessage directMime = new MimeMessage(Session.getInstance(new Properties()));
        org.mockito.Mockito.when(mockSender.createMimeMessage()).thenReturn(directMime);
        SmtpSessionPool directPool = new SmtpSessionPool(mockSender, properties, Clock.systemUTC());
        SmtpMailClient directClient = new SmtpMailClient(directPool, properties);
        directClient.send(bccMessage);
        assertThat(directMime.getRecipients(Message.RecipientType.TO)).isNull();
        assertThat(directMime.getRecipients(Message.RecipientType.BCC))
                .extracting(Address::toString)
                .containsExactly("m1@example.com", "m2@example.com");
        directPool.destroy();
    }

    @Test
    void shouldFilterOutSyntaxInvalidAddressesOrFailSanitizedWhenAllInvalid() {
        MailMessage mixed = MailMessage.ofTo(
                "notify@example.com",
                "白箱",
                List.of("bad@@address", "good@example.com"),
                "入组申请",
                "<p>正文敏感内容998877</p>");

        client.send(mixed);
        assertThat(backend.deliveries).singleElement()
                .extracting(d -> d.envelopeEmails)
                .isEqualTo(List.of("good@example.com"));

        MailMessage allBad = MailMessage.single(
                "notify@example.com", "白箱", "invalid@", "验证码", "<p>123456</p>");
        assertThatThrownBy(() -> client.send(allBad))
                .isInstanceOf(InvalidMailRecipientException.class)
                .satisfies(ex -> assertThat(ex.getMessage())
                        .doesNotContain("invalid@")
                        .doesNotContain("123456"));
    }

    @Test
    void shouldSelfHealPartialSendFailedByRetryingOnlyValidUnsentWithoutDuplicatingAlreadySent() throws Exception {
        Address[] sent = new Address[]{new InternetAddress("already@example.com")};
        Address[] validUnsent = new Address[]{new InternetAddress("ok1@example.com"), new InternetAddress("ok2@example.com")};
        Address[] invalid = new Address[]{new InternetAddress("dead@example.com")};
        backend.nextFailure = new SendFailedException("550 User dead@example.com not found", null, sent, validUnsent, invalid);

        client.send(MailMessage.ofTo(
                "notify@example.com",
                "白箱",
                List.of("already@example.com", "ok1@example.com", "dead@example.com", "ok2@example.com"),
                "删除申请",
                "<p>审核内容</p>"));

        // 第 1 次部分成功+部分无效被拦截，第 2 次同时剔除 dead 与已成功的 already，仅向未发送的 ok1/ok2 重发
        assertThat(backend.deliveries).singleElement().satisfies(delivery ->
                assertThat(delivery.envelopeEmails).containsExactly("ok1@example.com", "ok2@example.com"));
    }

    @Test
    void shouldSucceedWhenServerAlreadyDeliveredValidRecipientsOrThrowWhenAllRejected() throws Exception {
        backend.nextFailure = new SendFailedException(
                "550 Partial reject",
                null,
                new Address[]{new InternetAddress("ok@example.com")},
                new Address[0],
                new Address[]{new InternetAddress("dead@example.com")});

        client.send(MailMessage.ofTo(
                "notify@example.com",
                "白箱",
                List.of("ok@example.com", "dead@example.com"),
                "标题",
                "<p>正文</p>"));
        assertThat(backend.deliveries).isEmpty();

        backend.nextFailure = new SendFailedException(
                "550 dead@example.com rejected",
                null,
                new Address[0],
                new Address[0],
                new Address[]{new InternetAddress("dead@example.com")});

        assertThatThrownBy(() -> client.send(MailMessage.single(
                "notify@example.com", "白箱", "dead@example.com", "标题", "<p>机密正文</p>")))
                .isInstanceOf(InvalidMailRecipientException.class)
                .satisfies(ex -> assertThat(ex.getMessage())
                        .contains("invalidCount=1")
                        .doesNotContain("dead@example.com")
                        .doesNotContain("机密正文"));
    }

    @Test
    void shouldSanitizeSmtpDeliveryErrorsKeepingOnlyExceptionTypeAndStatusCode() throws Exception {
        backend.nextFailure = new MessagingException(
                "451 4.7.1 Rate limit exceeded for secret-user@example.com");

        assertThatThrownBy(() -> client.send(MailMessage.single(
                "notify@example.com", "白箱", "secret-user@example.com", "验证码", "<p>CODE-889900</p>")))
                .isInstanceOf(MailDeliveryException.class)
                .satisfies(ex -> assertThat(ex.getMessage())
                        .isEqualTo("发送邮件失败: MessagingException (smtpCode=451)")
                        .doesNotContain("secret-user@example.com")
                        .doesNotContain("CODE-889900"));

        // 无数字状态码、空消息异常、null 地址数组、嵌套 nextException 与重发再次失败的脱敏覆盖
        backend.nextFailure = new MessagingException();
        assertThatThrownBy(() -> client.send(MailMessage.single(
                "notify@example.com", "白箱", "hidden@example.com", "标题", "<p>正文</p>")))
                .isInstanceOf(MailDeliveryException.class)
                .hasMessage("发送邮件失败: MessagingException");

        backend.nextFailure = new SendFailedException(
                "550 rejected",
                null,
                null,
                null,
                new Address[]{new InternetAddress("dead@example.com", true)});
        assertThatThrownBy(() -> client.send(MailMessage.single(
                "notify@example.com", "白箱", "dead@example.com", "标题", "<p>正文</p>")))
                .isInstanceOf(InvalidMailRecipientException.class);
        pool.evictExpired();

        MessagingException wrapper = new MessagingException("Connection reset");
        wrapper.setNextException(new MessagingException("554 Transaction failed for hidden@example.com"));
        backend.nextFailure = wrapper;
        backend.secondFailure = wrapper;
        assertThatThrownBy(() -> client.send(MailMessage.single(
                "notify@example.com", "白箱", "hidden@example.com", "标题", "<p>正文</p>")))
                .isInstanceOf(MailDeliveryException.class)
                .hasMessage("发送邮件失败: MessagingException (smtpCode=554)");

        backend.nextFailure = new MessagingException("Socket closed without code");
        assertThatThrownBy(() -> client.send(MailMessage.single(
                "notify@example.com", "白箱", "hidden@example.com", "标题", "<p>正文</p>")))
                .isInstanceOf(MailDeliveryException.class)
                .hasMessage("发送邮件失败: MessagingException");

        // SendFailedException 无 invalidAddresses 或自愈重发再次失败时均安全转译为 MailDeliveryException
        backend.nextFailure = new SendFailedException("Temporary failure", null, new Address[0], new Address[0], new Address[0]);
        assertThatThrownBy(() -> client.send(MailMessage.single(
                "notify@example.com", "白箱", "hidden@example.com", "标题", "<p>正文</p>")))
                .isInstanceOf(MailDeliveryException.class)
                .hasMessage("发送邮件失败: SendFailedException");
        pool.destroy();

        // 在全新连接池上验证嵌套 SendFailedException + 自定义 Address 提取 + 重发再次失败分支
        pool = new SmtpSessionPool(backend, properties, Clock.systemUTC(), false);
        client = new SmtpMailClient(pool, properties);
        MessagingException nestedSfe = new MessagingException("outer") {
            @Override
            public synchronized Throwable getCause() {
                return null;
            }
        };
        nestedSfe.setNextException(new SendFailedException(
                "550 partial",
                null,
                new Address[0],
                new Address[]{new Address() {
                    @Override public String getType() { return "rfc822"; }
                    @Override public String toString() { return "ok@example.com"; }
                    @Override public boolean equals(Object address) { return false; }
                }},
                new Address[]{new InternetAddress("bad@example.com", true)}));
        backend.nextFailure = nestedSfe;
        backend.secondFailure = new MessagingException("421 Server busy");
        assertThatThrownBy(() -> client.send(MailMessage.ofTo(
                "notify@example.com", "白箱", List.of("ok@example.com", "bad@example.com"), "标题", "<p>正文</p>")))
                .isInstanceOf(MailDeliveryException.class)
                .hasMessage("发送邮件失败: MessagingException (smtpCode=421)");
    }

    private record DeliveryRecord(MimeMessage mimeMessage, List<String> envelopeEmails) {
    }

    private static final class RecordingBackend implements SmtpSessionPool.TransportBackend {
        private final Session session = Session.getInstance(new Properties());
        final List<DeliveryRecord> deliveries = new ArrayList<>();
        int openedConnections = 0;
        MessagingException nextFailure;
        MessagingException secondFailure;

        @Override
        public MimeMessage createMimeMessage() {
            return new MimeMessage(session);
        }

        @Override
        public boolean supportsPooling() {
            return true;
        }

        @Override
        public SmtpSessionPool.TransportHandle openConnected() {
            openedConnections++;
            return new SmtpSessionPool.TransportHandle() {
                private boolean connected = true;

                @Override
                public boolean isConnected() {
                    return connected;
                }

                @Override
                public void sendMessage(MimeMessage message, Address[] recipients) throws MessagingException {
                    if (nextFailure != null) {
                        MessagingException err = nextFailure;
                        nextFailure = secondFailure;
                        secondFailure = null;
                        throw err;
                    }
                    List<String> emails = Arrays.stream(recipients)
                            .map(addr -> addr instanceof InternetAddress ia ? ia.getAddress() : addr.toString())
                            .toList();
                    deliveries.add(new DeliveryRecord(message, emails));
                }

                @Override
                public void close() {
                    connected = false;
                }
            };
        }

        @Override
        public void sendDirect(MimeMessage message) {
            throw new UnsupportedOperationException();
        }
    }
}
