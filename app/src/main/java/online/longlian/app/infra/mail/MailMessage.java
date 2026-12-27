package online.longlian.app.infra.mail;

import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 通用不可变邮件投递模型，支持单发、多人并列 {@code To}、{@code To + CC} 抄送及 {@code BCC} 密送。
 */
public record MailMessage(
        String from,
        String fromPersonalName,
        List<String> to,
        List<String> cc,
        List<String> bcc,
        String subject,
        String htmlBody
) {

    public MailMessage {
        if (!StringUtils.hasText(from)) {
            throw new IllegalArgumentException("from cannot be blank");
        }
        if (!StringUtils.hasText(subject)) {
            throw new IllegalArgumentException("subject cannot be blank");
        }
        if (!StringUtils.hasText(htmlBody)) {
            throw new IllegalArgumentException("htmlBody cannot be blank");
        }
        from = from.trim();
        fromPersonalName = StringUtils.hasText(fromPersonalName) ? fromPersonalName.trim() : null;

        Set<String> seenLower = new HashSet<>();
        to = sanitizeAddresses(to, seenLower);
        cc = sanitizeAddresses(cc, seenLower);
        bcc = sanitizeAddresses(bcc, seenLower);

        if (to.isEmpty() && cc.isEmpty() && bcc.isEmpty()) {
            throw new IllegalArgumentException("recipients cannot be empty");
        }
    }

    public static MailMessage single(String from, String fromPersonalName, String to,
                                     String subject, String htmlBody) {
        if (!StringUtils.hasText(to)) {
            throw new IllegalArgumentException("to cannot be blank");
        }
        return new MailMessage(from, fromPersonalName, List.of(to), List.of(), List.of(), subject, htmlBody);
    }

    public static MailMessage ofTo(String from, String fromPersonalName, List<String> to,
                                   String subject, String htmlBody) {
        return new MailMessage(from, fromPersonalName, to, List.of(), List.of(), subject, htmlBody);
    }

    public static MailMessage ofBcc(String from, String fromPersonalName, List<String> bcc,
                                    String subject, String htmlBody) {
        return new MailMessage(from, fromPersonalName, List.of(), List.of(), bcc, subject, htmlBody);
    }

    public int totalRecipients() {
        return to.size() + cc.size() + bcc.size();
    }

    /**
     * 按单封邮件收件人上限切分为若干子邮件，保留各收件人原有的 {@code To / CC / BCC} 槽位语义。
     */
    public List<MailMessage> split(int maxRecipientsPerMail) {
        if (maxRecipientsPerMail <= 0) {
            throw new IllegalArgumentException("maxRecipientsPerMail must be positive");
        }
        if (totalRecipients() <= maxRecipientsPerMail) {
            return List.of(this);
        }
        List<SlotAddress> slots = new ArrayList<>(totalRecipients());
        for (String addr : to) {
            slots.add(new SlotAddress(Slot.TO, addr));
        }
        for (String addr : cc) {
            slots.add(new SlotAddress(Slot.CC, addr));
        }
        for (String addr : bcc) {
            slots.add(new SlotAddress(Slot.BCC, addr));
        }

        List<MailMessage> chunks = new ArrayList<>((slots.size() + maxRecipientsPerMail - 1) / maxRecipientsPerMail);
        for (int start = 0; start < slots.size(); start += maxRecipientsPerMail) {
            int end = Math.min(start + maxRecipientsPerMail, slots.size());
            List<String> chunkTo = new ArrayList<>();
            List<String> chunkCc = new ArrayList<>();
            List<String> chunkBcc = new ArrayList<>();
            for (int i = start; i < end; i++) {
                SlotAddress item = slots.get(i);
                switch (item.slot()) {
                    case TO -> chunkTo.add(item.address());
                    case CC -> chunkCc.add(item.address());
                    case BCC -> chunkBcc.add(item.address());
                }
            }
            chunks.add(new MailMessage(from, fromPersonalName, chunkTo, chunkCc, chunkBcc, subject, htmlBody));
        }
        return List.copyOf(chunks);
    }

    /**
     * 剔除指定的小写邮箱集合，返回仅包含剩余有效收件人的新邮件；若剔除后无剩余收件人则返回 {@code null}。
     */
    MailMessage withoutRecipients(Set<String> excludedLowerEmails) {
        if (excludedLowerEmails == null || excludedLowerEmails.isEmpty()) {
            return this;
        }
        List<String> nextTo = filterExcluded(to, excludedLowerEmails);
        List<String> nextCc = filterExcluded(cc, excludedLowerEmails);
        List<String> nextBcc = filterExcluded(bcc, excludedLowerEmails);
        if (nextTo.isEmpty() && nextCc.isEmpty() && nextBcc.isEmpty()) {
            return null;
        }
        return new MailMessage(from, fromPersonalName, nextTo, nextCc, nextBcc, subject, htmlBody);
    }

    private static List<String> sanitizeAddresses(Collection<String> raw, Set<String> seenLower) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<String> cleaned = new ArrayList<>(raw.size());
        for (String item : raw) {
            if (!StringUtils.hasText(item)) {
                continue;
            }
            String trimmed = item.trim();
            if (seenLower.add(trimmed.toLowerCase(Locale.ROOT))) {
                cleaned.add(trimmed);
            }
        }
        return List.copyOf(cleaned);
    }

    private static List<String> filterExcluded(List<String> source, Set<String> excludedLower) {
        if (source.isEmpty()) {
            return List.of();
        }
        List<String> kept = new ArrayList<>(source.size());
        for (String addr : source) {
            if (!excludedLower.contains(addr.toLowerCase(Locale.ROOT))) {
                kept.add(addr);
            }
        }
        return kept;
    }

    private enum Slot {
        TO, CC, BCC
    }

    private record SlotAddress(Slot slot, String address) {
    }
}
