package online.longlian.app.service.workflow.task.form;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.pojo.bo.common.TaskFormValuesResultBO;
import online.longlian.app.pojo.bo.common.TaskFormFieldBO;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TaskFormServiceTest {
    private final TaskFormService service = new TaskFormService();


    @Test
    void shouldRejectDuplicateUnknownAndInvalidSchemaFields() {
        TaskFormFieldBO text = field("title", "text", false);
        assertThatThrownBy(() -> service.validateFields(java.util.Collections.singletonList(null)))
                .isInstanceOf(AppException.class);
        assertThatThrownBy(() -> service.validateFields(List.of(text, text))).isInstanceOf(AppException.class);
        assertThatThrownBy(() -> service.validateFields(List.of(field("old", "group", false))))
                .isInstanceOf(AppException.class);
        assertThatThrownBy(() -> service.validateFields(List.of(new TaskFormFieldBO("", "Label", "text", false, List.of()))))
                .isInstanceOf(AppException.class);
        assertThatThrownBy(() -> service.validateFields(List.of(new TaskFormFieldBO("pick", "Label", "select", false, List.of()))))
                .isInstanceOf(AppException.class);
        assertThatThrownBy(() -> service.validateFields(List.of(new TaskFormFieldBO("pick", "Label", "select", false, List.of(" ")))))
                .isInstanceOf(AppException.class);
        assertThatThrownBy(() -> service.validateFields(List.of(new TaskFormFieldBO("pick", "Label", "select", false, List.of("A", "A")))))
                .isInstanceOf(AppException.class);
        assertThatThrownBy(() -> service.validateFields(List.of(new TaskFormFieldBO("title", "Label", "text", false, List.of("bad")))))
                .isInstanceOf(AppException.class);
    }

    @Test
    void shouldPreserveMultilineAndZeroWhileNormalizingOptionalEmptyValues() {
        List<TaskFormFieldBO> fields = List.of(field("notes", "textarea", true), field("count", "number", true),
                field("empty", "text", false), field("missing", "file", false));
        Map<String, Object> values = new HashMap<>();
        values.put("notes", " first\n  second \n");
        values.put("count", "0.00");
        values.put("empty", "");
        TaskFormValuesResultBO result = service.validateValues(fields, values);
        assertThat(result.values()).containsEntry("notes", " first\n  second \n").containsEntry("count", "0")
                .containsEntry("empty", null).containsEntry("missing", null);
        assertThat(result.resourceIds()).isEmpty();
        assertThat(service.parseValues(fields, result.serialize()).values()).isEqualTo(result.values());
    }

    @Test
    void shouldPreserveOptionalWhitespaceAndAcceptNonblankFieldKeys() {
        TaskFormFieldBO field = new TaskFormFieldBO("备注字段", "备注", "textarea", false, List.of());
        assertThat(service.parseFields(service.serializeFields(List.of(field)))).containsExactly(field);
        TaskFormValuesResultBO result = service.validateValues(List.of(field), Map.of("备注字段", " \n\t "));
        assertThat(result.values()).containsEntry("备注字段", " \n\t ");
    }

    @Test
    void shouldRejectRequiredUnknownNonStringAndNonfiniteValues() {
        List<TaskFormFieldBO> fields = List.of(field("count", "number", true));
        for (Map<String, Object> values : List.<Map<String, Object>>of(Map.of(), Map.of("count", ""),
                Map.of("count", "NaN"), Map.of("count", "Infinity"), Map.of("count", "1e999"),
                Map.of("count", 0), Map.of("count", "0", "unknown", "secret"))) {
            assertThatThrownBy(() -> service.validateValues(fields, values)).isInstanceOf(AppException.class);
        }
    }

    @Test
    void shouldRejectNumbersWhoseDisplayFormWouldExpandWithoutBound() {
        List<TaskFormFieldBO> fields = List.of(field("count", "number", true));
        for (String huge : List.of("1e-1000000", "1e1000000", "1e-13", "0.0000000000001",
                "1234567890123456789", "1234567890123456789012345",
                "1e2147483647", "9.99e2147483647", "1e-2147483647", "1e-2147483648", "1e18",
                "0." + "0".repeat(100) + "1")) {
            assertThatThrownBy(() -> service.validateValues(fields, Map.of("count", huge)))
                    .isInstanceOf(AppException.class);
        }
        assertThat(service.validateValues(fields, Map.of("count", "1e-12")).values())
                .containsEntry("count", "0.000000000001");
        assertThat(service.validateValues(fields, Map.of("count", "123456789012345678")).values())
                .containsEntry("count", "123456789012345678");
    }

    @Test
    void shouldEnforceSelectChoicesAndFileOnlyReferences() {
        TaskFormFieldBO choice = new TaskFormFieldBO("pick", "Choice", "select", true, List.of("A", "B"));
        assertThat(service.validateValues(List.of(choice), Map.of("pick", "A")).values()).containsEntry("pick", "A");
        assertThatThrownBy(() -> service.validateValues(List.of(choice), Map.of("pick", "C")))
                .isInstanceOf(AppException.class);
        List<TaskFormFieldBO> files = List.of(field("attachment", "file", true), field("other", "file", false));
        TaskFormValuesResultBO result = service.validateValues(files,
                Map.of("attachment", Map.of("fileId", "9007199254740993"), "other", Map.of("fileId", "9007199254740993")));
        assertThat(result.resourceIds()).containsExactly(9007199254740993L);
        for (Object bad : List.of("url", Map.of("fileId", 1), Map.of("fileId", "0"),
                Map.of("fileId", "9223372036854775808"), Map.of("fileId", "1", "url", "https://untrusted"))) {
            assertThatThrownBy(() -> service.validateValues(files, Map.of("attachment", bad)))
                    .isInstanceOf(AppException.class);
        }
        assertThatThrownBy(() -> service.validateValues(List.of(field("text", "text", false)),
                Map.of("text", Map.of("fileId", "1")))).isInstanceOf(AppException.class);
    }

    @Test
    void shouldRejectCorruptedFieldSnapshotsWithoutParserExceptions() {
        String invalidOptions = "[{\"key\":\"pick\",\"label\":\"选择\",\"type\":\"select\",\"required\":false,\"options\":[1]}]";
        String nonTextKey = "[{\"key\":1,\"label\":\"选择\",\"type\":\"select\",\"required\":false,\"options\":[]}]";
        String nonBooleanRequired = "[{\"key\":\"pick\",\"label\":\"选择\",\"type\":\"select\",\"required\":\"false\",\"options\":[]}]";
        String nonArrayOptions = "[{\"key\":\"pick\",\"label\":\"选择\",\"type\":\"select\",\"required\":false,\"options\":\"A\"}]";
        for (String stored : java.util.Arrays.asList(
                null, " ", invalidOptions, nonTextKey, nonBooleanRequired, nonArrayOptions, "[", "{}", "[{}]", "[1]", "[] extra")) {
            assertThatThrownBy(() -> service.parseFields(stored)).isInstanceOf(AppException.class);
        }
    }

    @Test
    void shouldReadPartialDraftWithoutRequiringEveryField() {
        List<TaskFormFieldBO> fields = List.of(field("title", "text", true), field("notes", "textarea", true));
        TaskFormValuesResultBO saved = service.validateDraftValues(fields, Map.of("title", "  "));

        assertThat(service.parseDraftValues(fields, saved.serialize()).values())
                .containsEntry("title", "  ")
                .containsEntry("notes", null);
        assertThatThrownBy(() -> service.parseValues(fields, saved.serialize())).isInstanceOf(AppException.class);
        assertThatThrownBy(() -> service.parseDraftValues(fields, "{")).isInstanceOf(AppException.class);
        assertThatThrownBy(() -> service.parseDraftValues(fields, "[]")).isInstanceOf(AppException.class);
    }

    @Test
    void shouldRejectCorruptedSubmissionSnapshotsWithoutParserExceptions() {
        List<TaskFormFieldBO> fields = List.of(field("title", "text", true));
        for (String stored : java.util.Arrays.asList(null, " ", "[]", "{", "{\"title\":\"ok\"} extra", "{\"title\":123}")) {
            assertThatThrownBy(() -> service.parseValues(fields, stored)).isInstanceOf(AppException.class);
        }
    }

    @Test
    void shouldRejectUndefinedFieldInDraft() {
        var fields = service.parseFields("[{\"key\":\"note\",\"label\":\"备注\",\"type\":\"text\",\"required\":false,\"options\":[]}]");
        assertThatThrownBy(() -> service.validateDraftValues(fields, Map.of("unknown", "x")))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("未定义字段");
    }

    private TaskFormFieldBO field(String key, String type, boolean required) {
        return new TaskFormFieldBO(key, key, type, required, List.of());
    }
}
