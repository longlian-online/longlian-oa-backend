package online.longlian.app.infra.mail;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MailMessageTest {

    @Test
    void shouldTrimAndDeduplicateRecipientsCaseInsensitivelyWithToCcBccPriority() {
        MailMessage message = new MailMessage(
                "  sender@example.com ",
                "  白箱通知  ",
                List.of(" Alice@example.com ", "bob@example.com", "alice@example.com", "  "),
                List.of("BOB@example.com", "carol@example.com"),
                List.of("Carol@example.com", "dave@example.com"),
                "标题",
                "<p>正文</p>");

        assertThat(message.from()).isEqualTo("sender@example.com");
        assertThat(message.fromPersonalName()).isEqualTo("白箱通知");
        assertThat(message.to()).containsExactly("Alice@example.com", "bob@example.com");
        assertThat(message.cc()).containsExactly("carol@example.com");
        assertThat(message.bcc()).containsExactly("dave@example.com");
        assertThat(message.totalRecipients()).isEqualTo(4);
    }

    @Test
    void shouldNormalizeBlankPersonalNameAndNullRecipientLists() {
        MailMessage message = new MailMessage(
                "sender@example.com",
                "   ",
                List.of("a@example.com"),
                null,
                null,
                "标题",
                "<p>正文</p>");

        assertThat(message.fromPersonalName()).isNull();
        assertThat(message.cc()).isEmpty();
        assertThat(message.bcc()).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void shouldRejectBlankRequiredFields(String blank) {
        assertThatThrownBy(() -> MailMessage.single(blank, "白箱", "a@example.com", "标题", "正文"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MailMessage.single("s@example.com", "白箱", blank, "标题", "正文"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MailMessage.single("s@example.com", "白箱", "a@example.com", blank, "正文"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MailMessage.single("s@example.com", "白箱", "a@example.com", "标题", blank))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectWhenAllRecipientBucketsAreEmpty() {
        assertThatThrownBy(() -> MailMessage.ofTo("s@example.com", "白箱", List.of("  "), "标题", "正文"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("recipients");
    }

    @Test
    void shouldSplitLargeRecipientListsPreservingToCcBccBuckets() {
        MailMessage message = new MailMessage(
                "s@example.com",
                "白箱",
                List.of("t1@example.com", "t2@example.com"),
                List.of("c1@example.com", "c2@example.com"),
                List.of("b1@example.com"),
                "标题",
                "<p>正文</p>");

        assertThatThrownBy(() -> message.split(0)).isInstanceOf(IllegalArgumentException.class);
        assertThat(message.split(5)).containsExactly(message);

        List<MailMessage> chunks = message.split(2);
        assertThat(chunks).hasSize(3);
        assertThat(chunks.get(0).to()).containsExactly("t1@example.com", "t2@example.com");
        assertThat(chunks.get(0).cc()).isEmpty();
        assertThat(chunks.get(1).to()).isEmpty();
        assertThat(chunks.get(1).cc()).containsExactly("c1@example.com", "c2@example.com");
        assertThat(chunks.get(2).bcc()).containsExactly("b1@example.com");
    }

    @Test
    void shouldRemoveExcludedRecipientsOrReturnNullWhenNoneRemain() {
        MailMessage message = MailMessage.ofBcc(
                "s@example.com", "白箱", List.of("A@example.com", "b@example.com"), "标题", "正文");

        assertThat(message.withoutRecipients(Set.of())).isSameAs(message);
        assertThat(message.withoutRecipients(null)).isSameAs(message);

        MailMessage partial = message.withoutRecipients(Set.of("a@example.com"));
        assertThat(partial).isNotNull();
        assertThat(partial.bcc()).containsExactly("b@example.com");

        assertThat(message.withoutRecipients(Set.of("a@example.com", "b@example.com"))).isNull();
    }
}
