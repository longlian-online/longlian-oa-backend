package online.longlian.app.infra.mail;

import jakarta.mail.Address;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Provider;
import jakarta.mail.SendFailedException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.URLName;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import online.longlian.app.common.properties.SmtpMailProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SmtpSessionPoolTest {

    @Test
    void shouldReuseWarmTransportAndRotateWhenMessageLimitReached() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-27T12:00:00Z"));
        SmtpMailProperties props = defaultProps();
        props.setMaxMessagesPerConnection(2);

        FakeBackend backend = new FakeBackend();
        SmtpSessionPool pool = new SmtpSessionPool(backend, props, clock, false);

        pool.send(sampleMime(), sampleRecipients());
        assertThat(backend.openedCount.get()).isEqualTo(1);
        assertThat(pool.idleCount()).isEqualTo(1);

        // 第 2 封复用同一条热连接，发完达上限 2 封自动关闭轮换
        pool.send(sampleMime(), sampleRecipients());
        assertThat(backend.openedCount.get()).isEqualTo(1);
        assertThat(pool.idleCount()).isZero();
        assertThat(backend.handles.get(0).closed.get()).isTrue();

        // 第 3 封打开新连接
        pool.send(sampleMime(), sampleRecipients());
        assertThat(backend.openedCount.get()).isEqualTo(2);
        assertThat(pool.idleCount()).isEqualTo(1);
        pool.destroy();
    }

    @Test
    void shouldEvictConnectionsExpiredByIdleTimeoutOrMaxLifetime() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-27T12:00:00Z"));
        SmtpMailProperties props = defaultProps();
        props.setIdleTimeoutMs(10_000L);
        props.setMaxConnectionLifetimeMs(25_000L);

        FakeBackend backend = new FakeBackend();
        SmtpSessionPool pool = new SmtpSessionPool(backend, props, clock, true);

        pool.send(sampleMime(), sampleRecipients());
        clock.advance(Duration.ofSeconds(5));
        // 连续第 2 封取消前一个定时清理任务并重置，尚未超时调用 evictExpired 时应保留在池中
        pool.send(sampleMime(), sampleRecipients());
        pool.evictExpired();
        assertThat(pool.idleCount()).isEqualTo(1);

        clock.advance(Duration.ofSeconds(11));
        pool.evictExpired();
        assertThat(pool.idleCount()).isZero();
        assertThat(backend.handles.get(0).closed.get()).isTrue();
        pool.destroy();

        // 验证不手动调用 evictExpired 时，后台定时线程自动驱逐过期空闲连接
        SmtpMailProperties autoEvictProps = defaultProps();
        autoEvictProps.setIdleTimeoutMs(100L);
        FakeBackend autoBackend = new FakeBackend();
        SmtpSessionPool autoPool = new SmtpSessionPool(autoBackend, autoEvictProps, clock, true);
        autoPool.send(sampleMime(), sampleRecipients());
        assertThat(autoPool.idleCount()).isEqualTo(1);
        clock.advance(Duration.ofMillis(200));
        org.awaitility.Awaitility.await()
                .atMost(Duration.ofSeconds(2))
                .pollInterval(Duration.ofMillis(20))
                .untilAsserted(() -> assertThat(autoPool.idleCount()).isZero());
        assertThat(autoBackend.handles.get(0).closed.get()).isTrue();
        autoPool.destroy();

        // 重新建连后持续保持活跃，直到触发 maxConnectionLifetimeMs
        pool = new SmtpSessionPool(backend, props, clock, false);
        pool.send(sampleMime(), sampleRecipients());
        clock.advance(Duration.ofSeconds(9));
        pool.send(sampleMime(), sampleRecipients());
        clock.advance(Duration.ofSeconds(9));
        pool.send(sampleMime(), sampleRecipients());
        assertThat(backend.openedCount.get()).isEqualTo(2);

        clock.advance(Duration.ofSeconds(8)); // 总存活 26s > 25s
        pool.send(sampleMime(), sampleRecipients());
        assertThat(backend.openedCount.get()).isEqualTo(3);
        assertThat(backend.handles.get(1).closed.get()).isTrue();
        pool.destroy();
    }

    @Test
    void shouldReconnectOnceWhenBorrowedWarmTransportFailsWithConnectionError() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-27T12:00:00Z"));
        FakeBackend backend = new FakeBackend();
        SmtpSessionPool pool = new SmtpSessionPool(backend, defaultProps(), clock, false);

        pool.send(sampleMime(), sampleRecipients());
        // 模拟空闲期间远端断开，下次 sendMessage 抛连接异常
        backend.handles.get(0).failNextSend = new MessagingException("421 Idle timeout");

        pool.send(sampleMime(), sampleRecipients());

        assertThat(backend.openedCount.get()).isEqualTo(2);
        assertThat(backend.handles.get(0).closed.get()).isTrue();
        assertThat(backend.handles.get(1).sentCount.get()).isEqualTo(1);
        pool.destroy();
    }

    @Test
    void shouldNotReconnectWhenFreshTransportFailsOrSendFailedExceptionOccurs() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-27T12:00:00Z"));
        FakeBackend backend = new FakeBackend();
        backend.failFirstSendOnNewHandle = new MessagingException("451 Temporary local problem");
        SmtpSessionPool pool = new SmtpSessionPool(backend, defaultProps(), clock, false);

        assertThatThrownBy(() -> pool.send(sampleMime(), sampleRecipients()))
                .isInstanceOf(MessagingException.class);
        assertThat(backend.openedCount.get()).isEqualTo(1);
        assertThat(pool.idleCount()).isZero();

        // 恢复正常后测试 SendFailedException：底层连接仍存活时应归还池中，不触发重连
        backend.failFirstSendOnNewHandle = null;
        pool.send(sampleMime(), sampleRecipients());
        backend.handles.get(1).failNextSend = new SendFailedException("550 Invalid recipient");

        assertThatThrownBy(() -> pool.send(sampleMime(), sampleRecipients()))
                .isInstanceOf(SendFailedException.class);
        assertThat(backend.openedCount.get()).isEqualTo(2);
        assertThat(pool.idleCount()).isEqualTo(1);
        pool.destroy();
    }

    @Test
    void shouldEnforceConcurrencyLimitAndRejectWhenTimedOutOrInterruptedOrClosed() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-27T12:00:00Z"));
        SmtpMailProperties props = defaultProps();
        props.setMaxConnections(1);
        props.setAcquireTimeoutMs(120L);

        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        FakeBackend backend = new FakeBackend() {
            @Override
            public SmtpSessionPool.TransportHandle openConnected() {
                FakeHandle handle = new FakeHandle() {
                    @Override
                    public void sendMessage(MimeMessage message, Address[] recipients) throws MessagingException {
                        entered.countDown();
                        try {
                            if (!release.await(5, TimeUnit.SECONDS)) {
                                throw new MessagingException("latch timeout");
                            }
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        super.sendMessage(message, recipients);
                    }
                };
                handles.add(handle);
                openedCount.incrementAndGet();
                return handle;
            }
        };
        SmtpSessionPool pool = new SmtpSessionPool(backend, props, clock, true);

        Thread holder = Thread.ofVirtual().start(() -> {
            try {
                pool.send(sampleMime(), sampleRecipients());
            } catch (Exception ignored) {
            }
        });
        assertThat(entered.await(3, TimeUnit.SECONDS)).isTrue();

        // 第 2 个调用方因单槽位被占满而等待超时
        assertThatThrownBy(() -> pool.send(sampleMime(), sampleRecipients()))
                .isInstanceOf(MessagingException.class)
                .hasMessageContaining("Timed out");

        // 测试等待期间中断恢复中断标志
        AtomicBoolean interruptRestored = new AtomicBoolean(false);
        Thread waiter = Thread.ofVirtual().start(() -> {
            Thread.currentThread().interrupt();
            assertThatThrownBy(() -> pool.send(sampleMime(), sampleRecipients()))
                    .isInstanceOf(MessagingException.class)
                    .hasMessageContaining("Interrupted");
            interruptRestored.set(Thread.currentThread().isInterrupted());
        });
        waiter.join(2_000);
        assertThat(interruptRestored.get()).isTrue();

        release.countDown();
        holder.join(2_000);

        pool.destroy();
        pool.destroy(); // 幂等
        assertThatThrownBy(() -> pool.send(sampleMime(), sampleRecipients()))
                .isInstanceOf(MessagingException.class)
                .hasMessageContaining("closed");
    }

    @Test
    void shouldFallbackToDirectSendForMockSenderAndPoolWithJavaMailSenderImpl() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-27T12:00:00Z"));
        JavaMailSender mockSender = mock(JavaMailSender.class);
        MimeMessage mime = sampleMime();
        when(mockSender.createMimeMessage()).thenReturn(mime);

        SmtpSessionPool fallbackPool = new SmtpSessionPool(mockSender, defaultProps(), clock);
        assertThat(fallbackPool.createMimeMessage()).isSameAs(mime);
        fallbackPool.send(mime, sampleRecipients());
        verify(mockSender).send(mime);
        fallbackPool.destroy();

        // 使用真实 JavaMailSenderImpl + 内存 Transport Provider 验证协议解析与 Transport 桥接
        InMemoryTransport.reset();
        Properties sessionProps = new Properties();
        Session customSession = Session.getInstance(sessionProps);
        customSession.addProvider(new Provider(
                Provider.Type.TRANSPORT, "memtest", InMemoryTransport.class.getName(), "test", "1.0"));

        JavaMailSenderImpl impl = new JavaMailSenderImpl();
        impl.setSession(customSession);
        impl.setProtocol("memtest");
        impl.setHost("smtp.example.internal");
        impl.setPort(465);
        impl.setPassword("ignored-when-no-username");

        SmtpSessionPool implPool = new SmtpSessionPool(impl, defaultProps(), clock);
        MimeMessage realMime = implPool.createMimeMessage();
        realMime.setFrom(new InternetAddress("from@example.com"));
        realMime.setRecipient(Message.RecipientType.TO, new InternetAddress("to@example.com"));
        realMime.setSubject("主题");
        realMime.setText("内容");
        realMime.setSentDate(new Date(1_700_000_000_000L));
        realMime.saveChanges();
        realMime.setHeader("Message-ID", "<fixed-id@example.com>");

        implPool.send(realMime, realMime.getAllRecipients());
        implPool.send(realMime, realMime.getAllRecipients());

        assertThat(InMemoryTransport.CONNECT_COUNT.get()).isEqualTo(1);
        assertThat(InMemoryTransport.SENT_COUNT.get()).isEqualTo(2);
        assertThat(realMime.getMessageID()).isEqualTo("<fixed-id@example.com>");
        implPool.destroy();
        assertThat(InMemoryTransport.CLOSE_COUNT.get()).isEqualTo(1);

        // 验证未显式指定 protocol 时从 Session 属性回退，且自动填充缺失的 SentDate
        InMemoryTransport.reset();
        Properties fallbackProps = new Properties();
        fallbackProps.setProperty("mail.transport.protocol", "memtest");
        Session fallbackSession = Session.getInstance(fallbackProps);
        fallbackSession.addProvider(new Provider(
                Provider.Type.TRANSPORT, "memtest", InMemoryTransport.class.getName(), "test", "1.0"));
        JavaMailSenderImpl defaultProtoSender = new JavaMailSenderImpl();
        defaultProtoSender.setSession(fallbackSession);
        defaultProtoSender.setHost("smtp.example.internal");
        defaultProtoSender.setUsername("mailer@example.com");
        defaultProtoSender.setPassword("secret");

        SmtpSessionPool defaultProtoPool = new SmtpSessionPool(defaultProtoSender, defaultProps(), clock);
        MimeMessage datelessMime = defaultProtoPool.createMimeMessage();
        datelessMime.setFrom(new InternetAddress("from@example.com"));
        datelessMime.setRecipient(Message.RecipientType.TO, new InternetAddress("to@example.com"));
        datelessMime.setSubject("主题");
        datelessMime.setText("内容");
        defaultProtoPool.send(datelessMime, datelessMime.getAllRecipients());
        assertThat(datelessMime.getSentDate()).isNotNull();
        defaultProtoPool.destroy();

        // 验证 protocol 与 session 属性均未设置时回退到 DEFAULT_PROTOCOL ("smtp")
        InMemoryTransport.reset();
        Session bareSession = Session.getInstance(new Properties());
        bareSession.setProvider(new Provider(
                Provider.Type.TRANSPORT, "smtp", InMemoryTransport.class.getName(), "test", "1.0"));
        JavaMailSenderImpl bareSender = new JavaMailSenderImpl();
        bareSender.setSession(bareSession);
        bareSender.setProtocol("");
        bareSender.setHost("smtp.example.internal");
        SmtpSessionPool barePool = new SmtpSessionPool(bareSender, defaultProps(), clock);
        barePool.send(datelessMime, datelessMime.getAllRecipients());
        assertThat(InMemoryTransport.CONNECT_COUNT.get()).isEqualTo(1);
        barePool.destroy();
    }

    @Test
    void shouldHandleReconnectFailuresAndDisconnectedSendFailedGracefully() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-27T12:00:00Z"));
        FakeBackend backend = new FakeBackend();
        SmtpSessionPool pool = new SmtpSessionPool(backend, defaultProps(), clock, false);

        // 1. 热连接失败，重连的新连接也抛 MessagingException，且 close 抛异常时静默吞掉
        pool.send(sampleMime(), sampleRecipients());
        backend.handles.get(0).failNextSend = new MessagingException("broken pipe");
        backend.handles.get(0).failOnClose = true;
        backend.failFirstSendOnNewHandle = new MessagingException("421 Service unavailable");

        assertThatThrownBy(() -> pool.send(sampleMime(), sampleRecipients()))
                .isInstanceOf(MessagingException.class)
                .hasMessageContaining("421");
        assertThat(pool.idleCount()).isZero();

        // 2. 热连接失败，重连的新连接抛 SendFailedException 且连接已断开
        backend.failFirstSendOnNewHandle = null;
        pool.send(sampleMime(), sampleRecipients());
        backend.handles.get(2).failNextSend = new MessagingException("eof");
        backend.disconnectOnNewHandle = true;
        backend.failFirstSendOnNewHandle = new SendFailedException("550 rejected");

        assertThatThrownBy(() -> pool.send(sampleMime(), sampleRecipients()))
                .isInstanceOf(SendFailedException.class);
        assertThat(pool.idleCount()).isZero();
        pool.destroy();
    }

    public static final class InMemoryTransport extends Transport {
        static final AtomicInteger CONNECT_COUNT = new AtomicInteger();
        static final AtomicInteger SENT_COUNT = new AtomicInteger();
        static final AtomicInteger CLOSE_COUNT = new AtomicInteger();

        public InMemoryTransport(Session session, URLName urlname) {
            super(session, urlname);
        }

        static void reset() {
            CONNECT_COUNT.set(0);
            SENT_COUNT.set(0);
            CLOSE_COUNT.set(0);
        }

        @Override
        protected boolean protocolConnect(String host, int port, String user, String password) {
            CONNECT_COUNT.incrementAndGet();
            return true;
        }

        @Override
        public void sendMessage(Message msg, Address[] addresses) {
            SENT_COUNT.incrementAndGet();
        }

        @Override
        public synchronized void close() throws MessagingException {
            if (isConnected()) {
                CLOSE_COUNT.incrementAndGet();
            }
            super.close();
        }
    }

    private static SmtpMailProperties defaultProps() {
        return new SmtpMailProperties();
    }

    private static MimeMessage sampleMime() {
        return new MimeMessage((Session) null);
    }

    private static Address[] sampleRecipients() {
        try {
            return new Address[]{new InternetAddress("to@example.com")};
        } catch (jakarta.mail.internet.AddressException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static class FakeBackend implements SmtpSessionPool.TransportBackend {
        final AtomicInteger openedCount = new AtomicInteger();
        final List<FakeHandle> handles = new ArrayList<>();
        MessagingException failFirstSendOnNewHandle;
        boolean disconnectOnNewHandle;

        @Override
        public MimeMessage createMimeMessage() {
            return sampleMime();
        }

        @Override
        public boolean supportsPooling() {
            return true;
        }

        @Override
        public SmtpSessionPool.TransportHandle openConnected() {
            FakeHandle handle = new FakeHandle();
            handle.failNextSend = failFirstSendOnNewHandle;
            if (disconnectOnNewHandle) {
                handle.connected.set(false);
            }
            handles.add(handle);
            openedCount.incrementAndGet();
            return handle;
        }

        @Override
        public void sendDirect(MimeMessage message) {
            throw new UnsupportedOperationException();
        }
    }

    private static class FakeHandle implements SmtpSessionPool.TransportHandle {
        final AtomicBoolean connected = new AtomicBoolean(true);
        final AtomicBoolean closed = new AtomicBoolean(false);
        final AtomicInteger sentCount = new AtomicInteger();
        MessagingException failNextSend;
        boolean failOnClose;

        @Override
        public boolean isConnected() {
            return connected.get() && !closed.get();
        }

        @Override
        public void sendMessage(MimeMessage message, Address[] recipients) throws MessagingException {
            if (failNextSend != null) {
                MessagingException ex = failNextSend;
                failNextSend = null;
                throw ex;
            }
            sentCount.incrementAndGet();
        }

        @Override
        public void close() throws MessagingException {
            closed.set(true);
            connected.set(false);
            if (failOnClose) {
                throw new MessagingException("close error");
            }
        }
    }

    private static final class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant initial) {
            this.current = initial;
        }

        void advance(Duration delta) {
            this.current = this.current.plus(delta);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }
}
