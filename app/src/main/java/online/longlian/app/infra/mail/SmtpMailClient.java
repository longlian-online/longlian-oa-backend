package online.longlian.app.infra.mail;

import jakarta.mail.Address;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.annotation.AllowExternalIoInLoop;
import online.longlian.app.common.properties.SmtpMailProperties;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 统一 SMTP 邮件投递客户端。
 * <p>
 * 负责将 {@link MailMessage} 组装为 MIME 消息并通过 {@link SmtpSessionPool} 投递，内置：
 * <ul>
 *   <li>单封收件人上限自动分片（超出上限时拆分为多封投递并复用同一热连接）；</li>
 *   <li>收件人语法预筛与 {@link SendFailedException} 局部坏邮箱自动剔除重发；</li>
 *   <li>异常消息脱敏（剥离邮箱明文与邮件正文，仅保留异常分类与 SMTP 响应码）。</li>
 * </ul>
 */
@Slf4j
@Component
public class SmtpMailClient {

    private static final String UNDISCLOSED_RECIPIENTS = "undisclosed-recipients:;";
    private static final Pattern SMTP_STATUS_CODE = Pattern.compile("(?:^|\\s)([245]\\d{2})(?:\\s|-|$)");

    private final SmtpSessionPool sessionPool;
    private final SmtpMailProperties properties;

    public SmtpMailClient(SmtpSessionPool sessionPool, SmtpMailProperties properties) {
        this.sessionPool = sessionPool;
        this.properties = properties;
    }

    public void send(MailMessage message) {
        Objects.requireNonNull(message, "MailMessage cannot be null");
        MailMessage syntaxCleaned = filterValidSyntaxRecipients(message);
        int maxPerMail = Math.max(1, properties.getMaxRecipientsPerMail());
        List<MailMessage> chunks = syntaxCleaned.split(maxPerMail);
        if (chunks.size() == 1) {
            sendChunkWithSelfHealing(chunks.get(0));
            return;
        }
        sendChunks(chunks);
    }

    @AllowExternalIoInLoop(reason = "单封邮件收件人超出 SMTP 单次投递上限时按分片逐封发送并复用热连接")
    private void sendChunks(List<MailMessage> chunks) {
        for (MailMessage chunk : chunks) {
            sendChunkWithSelfHealing(chunk);
        }
    }

    private void sendChunkWithSelfHealing(MailMessage chunk) {
        try {
            dispatchMime(chunk);
        } catch (Exception ex) {
            SendFailedException sendFailed = findSendFailedException(ex);
            if (sendFailed == null) {
                throw sanitizeDeliveryException(ex);
            }
            handleSendFailed(chunk, sendFailed);
        }
    }

    private void handleSendFailed(MailMessage chunk, SendFailedException sendFailed) {
        Set<String> invalidLower = extractLowerEmails(sendFailed.getInvalidAddresses());
        Set<String> validUnsentLower = extractLowerEmails(sendFailed.getValidUnsentAddresses());
        Set<String> validSentLower = extractLowerEmails(sendFailed.getValidSentAddresses());

        if (invalidLower.isEmpty()) {
            throw sanitizeDeliveryException(sendFailed);
        }

        if (!validUnsentLower.isEmpty()) {
            MailMessage retryChunk = chunk.withoutRecipients(invalidLower);
            if (retryChunk != null) {
                log.warn("SMTP 群发存在 {} 个无效收件人，已自动剔除并对剩余 {} 个收件人重发",
                        invalidLower.size(), retryChunk.totalRecipients());
                try {
                    dispatchMime(retryChunk);
                    return;
                } catch (Exception retryEx) {
                    throw sanitizeDeliveryException(retryEx);
                }
            }
        }

        if (!validSentLower.isEmpty()) {
            log.warn("SMTP 群发已完成 {} 个有效收件人投递，忽略 {} 个无效收件人",
                    validSentLower.size(), invalidLower.size());
            return;
        }

        throw new InvalidMailRecipientException(
                "收件人邮箱地址被拒绝 (invalidCount=" + invalidLower.size() + ")", sendFailed);
    }

    private void dispatchMime(MailMessage chunk) throws MessagingException, UnsupportedEncodingException {
        MimeMessage mimeMessage = sessionPool.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, false, "UTF-8");

        if (StringUtils.hasText(chunk.fromPersonalName())) {
            helper.setFrom(chunk.from(), chunk.fromPersonalName());
        } else {
            helper.setFrom(chunk.from());
        }

        if (!chunk.to().isEmpty()) {
            helper.setTo(chunk.to().toArray(String[]::new));
        } else if (chunk.cc().isEmpty()) {
            mimeMessage.setRecipients(Message.RecipientType.TO,
                    InternetAddress.parse(UNDISCLOSED_RECIPIENTS, false));
        }

        if (!chunk.cc().isEmpty()) {
            helper.setCc(chunk.cc().toArray(String[]::new));
        }
        if (!chunk.bcc().isEmpty()) {
            helper.setBcc(chunk.bcc().toArray(String[]::new));
        }

        helper.setSubject(chunk.subject());
        helper.setText(chunk.htmlBody(), true);

        Address[] rawRecipients = mimeMessage.getAllRecipients();
        Address[] envelopeRecipients = filterNonGroupAddresses(rawRecipients);
        if (envelopeRecipients.length == 0) {
            throw new InvalidMailRecipientException("无有效信封收件人地址");
        }
        if (sessionPool.supportsPooling() && !chunk.bcc().isEmpty()) {
            mimeMessage.setRecipients(Message.RecipientType.BCC, (Address[]) null);
        }
        mimeMessage.saveChanges();
        sessionPool.send(mimeMessage, envelopeRecipients);
    }

    private static Address[] filterNonGroupAddresses(Address[] rawRecipients) {
        if (rawRecipients == null || rawRecipients.length == 0) {
            return new Address[0];
        }
        List<Address> realAddresses = new ArrayList<>(rawRecipients.length);
        for (Address addr : rawRecipients) {
            if (addr instanceof InternetAddress ia && ia.isGroup()) {
                continue;
            }
            realAddresses.add(addr);
        }
        return realAddresses.toArray(Address[]::new);
    }

    private static MailMessage filterValidSyntaxRecipients(MailMessage message) {
        Set<String> invalidLower = new HashSet<>();
        collectSyntaxInvalid(message.to(), invalidLower);
        collectSyntaxInvalid(message.cc(), invalidLower);
        collectSyntaxInvalid(message.bcc(), invalidLower);
        if (invalidLower.isEmpty()) {
            return message;
        }
        MailMessage cleaned = message.withoutRecipients(invalidLower);
        if (cleaned == null) {
            throw new InvalidMailRecipientException(
                    "收件人邮箱格式无效 (invalidCount=" + invalidLower.size() + ")");
        }
        log.warn("邮件预检剔除 {} 个格式非法的收件人地址，继续向剩余 {} 个收件人投递",
                invalidLower.size(), cleaned.totalRecipients());
        return cleaned;
    }

    private static void collectSyntaxInvalid(List<String> addresses, Set<String> invalidLower) {
        for (String addr : addresses) {
            if (!isValidEmailSyntax(addr)) {
                invalidLower.add(addr.toLowerCase(Locale.ROOT));
            }
        }
    }

    private static boolean isValidEmailSyntax(String address) {
        try {
            InternetAddress parsed = new InternetAddress(address, true);
            parsed.validate();
            return true;
        } catch (AddressException ex) {
            return false;
        }
    }

    private static SendFailedException findSendFailedException(Throwable error) {
        Throwable cursor = error;
        int depth = 0;
        while (cursor != null && depth < 10) {
            if (cursor instanceof SendFailedException sfe) {
                return sfe;
            }
            if (cursor instanceof MessagingException me && me.getNextException() instanceof SendFailedException nextSfe) {
                return nextSfe;
            }
            cursor = cursor.getCause();
            depth++;
        }
        return null;
    }

    private static Set<String> extractLowerEmails(Address[] addresses) {
        if (addresses == null || addresses.length == 0) {
            return Set.of();
        }
        List<String> extracted = new ArrayList<>(addresses.length);
        for (Address address : addresses) {
            if (address instanceof InternetAddress ia && StringUtils.hasText(ia.getAddress())) {
                extracted.add(ia.getAddress().trim().toLowerCase(Locale.ROOT));
            } else if (address != null && StringUtils.hasText(address.toString())) {
                extracted.add(address.toString().trim().toLowerCase(Locale.ROOT));
            }
        }
        return Set.copyOf(extracted);
    }

    static MailDeliveryException sanitizeDeliveryException(Throwable error) {
        String typeName = error.getClass().getSimpleName();
        Integer smtpCode = extractSmtpStatusCode(error);
        String summary = smtpCode != null
                ? "发送邮件失败: " + typeName + " (smtpCode=" + smtpCode + ")"
                : "发送邮件失败: " + typeName;
        return new MailDeliveryException(summary, error);
    }

    private static Integer extractSmtpStatusCode(Throwable error) {
        Throwable cursor = error;
        int depth = 0;
        while (cursor != null && depth < 10) {
            Integer code = matchStatusCode(cursor.getMessage());
            if (code != null) {
                return code;
            }
            if (cursor instanceof MessagingException me && me.getNextException() != null) {
                Integer nextCode = matchStatusCode(me.getNextException().getMessage());
                if (nextCode != null) {
                    return nextCode;
                }
            }
            cursor = cursor.getCause();
            depth++;
        }
        return null;
    }

    private static Integer matchStatusCode(String rawMessage) {
        if (!StringUtils.hasText(rawMessage)) {
            return null;
        }
        Matcher matcher = SMTP_STATUS_CODE.matcher(rawMessage);
        if (matcher.find()) {
            return Integer.valueOf(matcher.group(1));
        }
        return null;
    }
}
