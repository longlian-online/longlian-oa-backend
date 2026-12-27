package online.longlian.app.infra.mail;

import jakarta.annotation.PreDestroy;
import jakarta.mail.Address;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.properties.SmtpMailProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.util.Deque;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 按需热复用 + 短空闲即焚的 SMTP 会话池。
 * <p>
 * 同一投递波次内的单发通知、群发通知、系统通知与验证码邮件共享已建立 TLS 握手和认证的 {@link Transport}，
 * 通过公平信号量限制对企业邮的并发连接数；波次结束后空闲超时自动关闭连接，平时保持零常驻连接。
 */
@Slf4j
@Component
class SmtpSessionPool {

    interface TransportHandle {
        boolean isConnected();

        void sendMessage(MimeMessage message, Address[] recipients) throws MessagingException;

        void close() throws MessagingException;
    }

    interface TransportBackend {
        MimeMessage createMimeMessage();

        boolean supportsPooling();

        TransportHandle openConnected() throws MessagingException;

        void sendDirect(MimeMessage message);
    }

    private final TransportBackend backend;
    private final SmtpMailProperties properties;
    private final Clock clock;
    private final Semaphore permits;
    private final Deque<PooledTransport> idleQueue = new ConcurrentLinkedDeque<>();
    private final ScheduledExecutorService cleaner;
    private final AtomicReference<ScheduledFuture<?>> pendingEviction = new AtomicReference<>();
    private final AtomicBoolean closed = new AtomicBoolean(false);

    @Autowired
    SmtpSessionPool(JavaMailSender mailSender, SmtpMailProperties properties, Clock clock) {
        this(new JavaMailSenderBackend(mailSender), properties, clock, true);
    }

    SmtpSessionPool(TransportBackend backend, SmtpMailProperties properties, Clock clock, boolean enableBackgroundEviction) {
        this.backend = backend;
        this.properties = properties;
        this.clock = clock;
        int maxConn = Math.max(1, properties.getMaxConnections());
        this.permits = new Semaphore(maxConn, true);
        if (enableBackgroundEviction) {
            this.cleaner = Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "smtp-session-evictor");
                thread.setDaemon(true);
                return thread;
            });
        } else {
            this.cleaner = null;
        }
    }

    MimeMessage createMimeMessage() {
        return backend.createMimeMessage();
    }

    boolean supportsPooling() {
        return backend.supportsPooling();
    }

    void send(MimeMessage message, Address[] recipients) throws MessagingException {
        if (closed.get()) {
            throw new MessagingException("SMTP session pool is already closed");
        }
        acquirePermit();
        try {
            if (!backend.supportsPooling()) {
                backend.sendDirect(message);
                return;
            }
            sendWithPooledTransport(message, recipients);
        } finally {
            permits.release();
        }
    }

    private void sendWithPooledTransport(MimeMessage message, Address[] recipients) throws MessagingException {
        long now = clock.millis();
        BorrowedSession borrowed = borrowOrOpen(now);
        PooledTransport current = borrowed.transport();
        try {
            current.handle.sendMessage(message, recipients);
            returnToPoolOrClose(current, clock.millis());
        } catch (SendFailedException sendFailed) {
            settleAfterSendFailed(current);
            throw sendFailed;
        } catch (MessagingException | RuntimeException ex) {
            closeQuietly(current);
            if (!borrowed.reusedFromIdle()) {
                throw ex;
            }
            // 复用的热连接可能恰好被企业邮服务端静默断开，自动新建连接重试 1 次
            PooledTransport fresh = openFresh(clock.millis());
            try {
                fresh.handle.sendMessage(message, recipients);
                returnToPoolOrClose(fresh, clock.millis());
            } catch (SendFailedException sendFailed) {
                settleAfterSendFailed(fresh);
                throw sendFailed;
            } catch (MessagingException | RuntimeException retryEx) {
                closeQuietly(fresh);
                throw retryEx;
            }
        }
    }

    private void settleAfterSendFailed(PooledTransport session) {
        if (session.handle.isConnected()) {
            returnToPoolOrClose(session, clock.millis());
        } else {
            closeQuietly(session);
        }
    }

    private BorrowedSession borrowOrOpen(long now) throws MessagingException {
        PooledTransport candidate;
        while ((candidate = idleQueue.pollFirst()) != null) {
            if (isReusable(candidate, now)) {
                return new BorrowedSession(candidate, true);
            }
            closeQuietly(candidate);
        }
        return new BorrowedSession(openFresh(now), false);
    }

    private PooledTransport openFresh(long now) throws MessagingException {
        return new PooledTransport(backend.openConnected(), now);
    }

    private void returnToPoolOrClose(PooledTransport session, long now) {
        session.recordSend(now);
        if (closed.get() || !isReusable(session, now)) {
            closeQuietly(session);
            return;
        }
        idleQueue.offerFirst(session);
        scheduleIdleEviction();
    }

    private boolean isReusable(PooledTransport session, long now) {
        long idleLimit = Math.max(0L, properties.getIdleTimeoutMs());
        long lifetimeLimit = Math.max(1L, properties.getMaxConnectionLifetimeMs());
        int maxMessages = Math.max(1, properties.getMaxMessagesPerConnection());
        if (session.sentCount >= maxMessages) {
            return false;
        }
        if (now - session.createdAtMillis >= lifetimeLimit) {
            return false;
        }
        if (idleLimit == 0L || now - session.lastUsedAtMillis >= idleLimit) {
            return false;
        }
        return session.handle.isConnected();
    }

    private void scheduleIdleEviction() {
        if (cleaner == null || closed.get()) {
            return;
        }
        long delayMs = Math.max(100L, properties.getIdleTimeoutMs());
        ScheduledFuture<?> next = cleaner.schedule(this::evictExpired, delayMs, TimeUnit.MILLISECONDS);
        ScheduledFuture<?> previous = pendingEviction.getAndSet(next);
        if (previous != null) {
            previous.cancel(false);
        }
    }

    void evictExpired() {
        long now = clock.millis();
        int remaining = idleQueue.size();
        for (int i = 0; i < remaining; i++) {
            PooledTransport session = idleQueue.pollLast();
            if (session != null) {
                if (!closed.get() && isReusable(session, now)) {
                    idleQueue.offerFirst(session);
                } else {
                    closeQuietly(session);
                }
            }
        }
    }

    int idleCount() {
        return idleQueue.size();
    }

    private void acquirePermit() throws MessagingException {
        long timeoutMs = Math.max(100L, properties.getAcquireTimeoutMs());
        try {
            if (!permits.tryAcquire(timeoutMs, TimeUnit.MILLISECONDS)) {
                throw new MessagingException("Timed out waiting for available SMTP connection slot");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new MessagingException("Interrupted while waiting for SMTP connection slot", interrupted);
        }
    }

    @PreDestroy
    public void destroy() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        ScheduledFuture<?> pending = pendingEviction.getAndSet(null);
        if (pending != null) {
            pending.cancel(false);
        }
        if (cleaner != null) {
            cleaner.shutdownNow();
        }
        evictAll();
    }

    private void evictAll() {
        PooledTransport session;
        while ((session = idleQueue.pollFirst()) != null) {
            closeQuietly(session);
        }
    }

    private static void closeQuietly(PooledTransport session) {
        try {
            session.handle.close();
        } catch (MessagingException | RuntimeException ex) {
            log.debug("关闭空闲 SMTP 连接时忽略异常: {}", ex.getClass().getSimpleName());
        }
    }

    private record BorrowedSession(PooledTransport transport, boolean reusedFromIdle) {
    }

    private static final class PooledTransport {
        final TransportHandle handle;
        final long createdAtMillis;
        long lastUsedAtMillis;
        int sentCount;

        PooledTransport(TransportHandle handle, long now) {
            this.handle = handle;
            this.createdAtMillis = now;
            this.lastUsedAtMillis = now;
            this.sentCount = 0;
        }

        void recordSend(long now) {
            this.lastUsedAtMillis = now;
            this.sentCount++;
        }
    }

    static final class JavaMailSenderBackend implements TransportBackend {
        private final JavaMailSender mailSender;

        JavaMailSenderBackend(JavaMailSender mailSender) {
            this.mailSender = mailSender;
        }

        @Override
        public MimeMessage createMimeMessage() {
            return mailSender.createMimeMessage();
        }

        @Override
        public boolean supportsPooling() {
            return mailSender instanceof JavaMailSenderImpl impl && StringUtils.hasText(impl.getHost());
        }

        @Override
        public TransportHandle openConnected() throws MessagingException {
            JavaMailSenderImpl impl = (JavaMailSenderImpl) mailSender;
            Session session = impl.getSession();
            String protocol = impl.getProtocol();
            if (!StringUtils.hasText(protocol)) {
                protocol = session.getProperty("mail.transport.protocol");
            }
            if (!StringUtils.hasText(protocol)) {
                protocol = JavaMailSenderImpl.DEFAULT_PROTOCOL;
            }
            Transport transport = session.getTransport(protocol);
            String username = StringUtils.hasText(impl.getUsername()) ? impl.getUsername() : null;
            String password = impl.getPassword();
            if (username == null && StringUtils.hasText(password)) {
                password = null;
            }
            transport.connect(impl.getHost(), impl.getPort(), username, password);
            return new JakartaTransportHandle(transport);
        }

        @Override
        public void sendDirect(MimeMessage message) {
            mailSender.send(message);
        }
    }

    private record JakartaTransportHandle(Transport transport) implements TransportHandle {
        @Override
        public boolean isConnected() {
            return transport.isConnected();
        }

        @Override
        public void sendMessage(MimeMessage message, Address[] recipients) throws MessagingException {
            if (message.getSentDate() == null) {
                message.setSentDate(new java.util.Date());
            }
            String messageId = message.getMessageID();
            message.saveChanges();
            if (messageId != null) {
                message.setHeader("Message-ID", messageId);
            }
            transport.sendMessage(message, recipients);
        }

        @Override
        public void close() throws MessagingException {
            transport.close();
        }
    }
}
