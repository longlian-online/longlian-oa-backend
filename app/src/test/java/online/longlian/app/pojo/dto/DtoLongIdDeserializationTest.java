package online.longlian.app.pojo.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.common.config.JacksonConfig;
import online.longlian.app.pojo.dto.app.OrgIdDTO;
import online.longlian.app.pojo.dto.app.ProjectItemNodeCreateDTO;
import online.longlian.app.pojo.dto.orgadmin.TaskTemplateNodeDTO;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 请求 DTO 的 Long 型 ID 不依赖序列化注解，字符串和数字都能绑定为 Long。
 */
class DtoLongIdDeserializationTest {

    private final ObjectMapper objectMapper = JacksonConfig.createObjectMapper();

    @Test
    void shouldReadStringIdAsLong() throws Exception {
        OrgIdDTO dto = objectMapper.readValue("{\"orgId\":\"123\"}", OrgIdDTO.class);

        assertThat(dto.getOrgId()).isEqualTo(123L);
    }

    @Test
    void shouldReadNumericIdAsLong() throws Exception {
        OrgIdDTO dto = objectMapper.readValue("{\"orgId\":123}", OrgIdDTO.class);

        assertThat(dto.getOrgId()).isEqualTo(123L);
    }

    @Test
    void shouldReadSnowflakeStringIdBeyondJsSafeInteger() throws Exception {
        OrgIdDTO dto = objectMapper.readValue("{\"orgId\":\"9007199254740993\"}", OrgIdDTO.class);

        assertThat(dto.getOrgId()).isEqualTo(9007199254740993L);
    }

    @Test
    void shouldReadNestedStringIdsAsLong() throws Exception {
        ProjectItemNodeCreateDTO dto = objectMapper.readValue("""
                {"baseTaskId":"9","sort":1,"parallelSort":1,"assigneeId":"7"}
                """, ProjectItemNodeCreateDTO.class);

        assertThat(dto.getBaseTaskId()).isEqualTo(9L);
        assertThat(dto.getAssigneeId()).isEqualTo(7L);
    }

    @Test
    void shouldReadOrgAdminStringIdAsLong() throws Exception {
        TaskTemplateNodeDTO dto = objectMapper.readValue("{\"baseTaskId\":\"9\",\"sort\":1}", TaskTemplateNodeDTO.class);

        assertThat(dto.getBaseTaskId()).isEqualTo(9L);
    }
}
