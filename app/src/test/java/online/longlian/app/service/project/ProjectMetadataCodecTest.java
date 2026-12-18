package online.longlian.app.service.project;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.pojo.bo.project.ProjectCustomFieldBO;
import online.longlian.app.pojo.bo.project.ProjectTagBO;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProjectMetadataCodecTest {

    @Test
    void shouldParseNullBlankAndInvalidMetadataAsEmptyLists() {
        assertThat(ProjectMetadataCodec.parse(null))
                .isEqualTo(new ProjectMetadataCodec.ParsedMetadata(List.of(), List.of()));
        assertThat(ProjectMetadataCodec.parse("  "))
                .isEqualTo(new ProjectMetadataCodec.ParsedMetadata(List.of(), List.of()));
        assertThat(ProjectMetadataCodec.parse("{invalid"))
                .isEqualTo(new ProjectMetadataCodec.ParsedMetadata(List.of(), List.of()));
        assertThat(ProjectMetadataCodec.parse("[]"))
                .isEqualTo(new ProjectMetadataCodec.ParsedMetadata(List.of(), List.of()));
        assertThat(ProjectMetadataCodec.parse("{\"tags\":\"bad\",\"fields\":\"bad\"}"))
                .isEqualTo(new ProjectMetadataCodec.ParsedMetadata(List.of(), List.of()));
        assertThat(ProjectMetadataCodec.parse(
                "{\"tags\":[123,{\"key\":123}],\"fields\":[123,{\"name\":123}]}"))
                .isEqualTo(new ProjectMetadataCodec.ParsedMetadata(List.of(), List.of()));
        assertThat(ProjectMetadataCodec.encode(null, null)).isEqualTo("{\"tags\":[]}");
    }

    @Test
    void shouldEncodeAndParseTagsAndCustomFieldsRoundTrip() {
        String encoded = ProjectMetadataCodec.encode(
                List.of(
                        new ProjectTagBO("加急", null, "amber"),
                        new ProjectTagBO("图源", "单行本", "")),
                List.of(
                        new ProjectCustomFieldBO("作者", "张三"),
                        new ProjectCustomFieldBO("备注", null)));

        ProjectMetadataValidator.validate(encoded);
        ProjectMetadataCodec.ParsedMetadata parsed = ProjectMetadataCodec.parse(encoded);
        assertThat(parsed.tags()).containsExactly(
                new ProjectTagBO("加急", null, "amber"),
                new ProjectTagBO("图源", "单行本", null));
        assertThat(parsed.customFields()).containsExactly(
                new ProjectCustomFieldBO("作者", "张三"),
                new ProjectCustomFieldBO("备注", ""));
    }

    @Test
    void shouldRejectNullTagOrNullCustomFieldEntriesOnEncode() {
        assertThatThrownBy(() -> ProjectMetadataCodec.encode(
                Arrays.asList(new ProjectTagBO("加急", null, null), null), List.of()))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode()));
        assertThatThrownBy(() -> ProjectMetadataCodec.encode(
                List.of(), Arrays.asList(new ProjectCustomFieldBO("作者", "甲"), null)))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode()));
    }

    @Test
    void shouldMergeTagsAndCustomFieldsIndependently() {
        String existing = "{\"tags\":[{\"key\":\"连载\",\"color\":\"blue\"}],\"fields\":[{\"name\":\"作者\",\"value\":\"原名\"}]}";

        assertThat(ProjectMetadataCodec.merge(existing, null, null)).isEqualTo(existing);
        assertThat(ProjectMetadataCodec.merge(null, null, null)).isEqualTo("{\"tags\":[]}");

        String updatedFieldsOnly = ProjectMetadataCodec.merge(
                existing, null, List.of(new ProjectCustomFieldBO("作者", "新名")));
        ProjectMetadataCodec.ParsedMetadata afterFields = ProjectMetadataCodec.parse(updatedFieldsOnly);
        assertThat(afterFields.tags()).containsExactly(new ProjectTagBO("连载", null, "blue"));
        assertThat(afterFields.customFields()).containsExactly(new ProjectCustomFieldBO("作者", "新名"));

        String updatedTagsOnly = ProjectMetadataCodec.merge(
                existing, List.of(new ProjectTagBO("完结", "全12卷", "green")), null);
        ProjectMetadataCodec.ParsedMetadata afterTags = ProjectMetadataCodec.parse(updatedTagsOnly);
        assertThat(afterTags.tags()).containsExactly(new ProjectTagBO("完结", "全12卷", "green"));
        assertThat(afterTags.customFields()).containsExactly(new ProjectCustomFieldBO("作者", "原名"));

        String clearedAll = ProjectMetadataCodec.merge(existing, List.of(), List.of());
        ProjectMetadataCodec.ParsedMetadata afterClear = ProjectMetadataCodec.parse(clearedAll);
        assertThat(afterClear.tags()).isEmpty();
        assertThat(afterClear.customFields()).isEmpty();
    }
}
