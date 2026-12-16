package online.longlian.app.common.config;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.exc.InvalidFormatException;
import io.opentelemetry.api.OpenTelemetry;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.app.common.constants.OpenApiConstants;
import online.longlian.app.common.handler.ResultResponseBodyAdvice;
import online.longlian.app.common.metrics.ApiResultMetrics;
import online.longlian.app.common.result.Result;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.security.CurrentUserContext;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.controller.admin.AdminController;
import online.longlian.app.controller.open.OpenTaskCommandController;
import online.longlian.app.controller.open.OpenTaskCommandService;
import online.longlian.app.infra.idempotency.OpenWriteCommandService;
import online.longlian.app.pojo.vo.app.NotificationSourceVO;
import online.longlian.app.pojo.vo.app.NotificationTaskSlotVO;
import online.longlian.app.pojo.vo.app.NotificationVO;
import online.longlian.app.pojo.vo.app.ProductReleaseCurrentVO;
import online.longlian.app.service.admin.account.AdminManagementService;
import online.longlian.common.enumeration.ProjectStatus;
import online.longlian.common.enumeration.Status;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.ByteArrayHttpMessageConverter;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class JacksonConfigTest {

    private final JsonMapper objectMapper = JacksonConfig.createObjectMapper();

    @Test
    void shouldSerializeAnnotatedLongIdsAcrossClassRecordNestedVoAndCollections() throws Exception {
        long bigId = 9007199254740993L;
        NestedVo child = new NestedVo(bigId, 7L, null);
        RecordVo record = new RecordVo(bigId + 1, 42L, "rec");
        ContainerVo container = new ContainerVo(
                bigId,
                88L,
                100L,
                record,
                child,
                List.of(child),
                Arrays.asList(bigId, null, 2L),
                "keep-as-string"
        );

        JsonNode root = objectMapper.readTree(objectMapper.writeValueAsString(container));

        assertThat(root.get("id").isTextual()).isTrue();
        assertThat(root.get("id").asText()).isEqualTo("9007199254740993");
        assertThat(root.get("primitiveId").isTextual()).isTrue();
        assertThat(root.get("primitiveId").asText()).isEqualTo("88");
        assertThat(root.get("count").isNumber()).isTrue();
        assertThat(root.get("count").asLong()).isEqualTo(100L);

        assertThat(root.get("record").get("id").isTextual()).isTrue();
        assertThat(root.get("record").get("id").asText()).isEqualTo("9007199254740994");
        assertThat(root.get("record").get("count").isNumber()).isTrue();
        assertThat(root.get("record").get("count").asLong()).isEqualTo(42L);

        assertThat(root.get("nested").get("id").isTextual()).isTrue();
        assertThat(root.get("nested").get("id").asText()).isEqualTo("9007199254740993");
        assertThat(root.get("nested").has("nullableId")).isFalse();

        assertThat(root.get("nestedList").get(0).get("id").isTextual()).isTrue();
        assertThat(root.get("nestedList").get(0).get("id").asText()).isEqualTo("9007199254740993");

        JsonNode idList = root.get("idList");
        assertThat(idList.isArray()).isTrue();
        assertThat(idList).hasSize(3);
        assertThat(idList.get(0).isTextual()).isTrue();
        assertThat(idList.get(0).asText()).isEqualTo("9007199254740993");
        assertThat(idList.get(1).isNull()).isTrue();
        assertThat(idList.get(2).isTextual()).isTrue();
        assertThat(idList.get(2).asText()).isEqualTo("2");
        assertThat(root.get("nonLongAnnotated").asText()).isEqualTo("keep-as-string");
    }

    @Test
    void shouldDeserializeLongFromBothStringAndNumber() throws Exception {
        LongInput fromString = objectMapper.readValue("{\"id\":\"9007199254740993\",\"unknownField\":1}", LongInput.class);
        LongInput fromNumber = objectMapper.readValue("{\"id\":123}", LongInput.class);

        assertThat(fromString.getId()).isEqualTo(9007199254740993L);
        assertThat(fromNumber.getId()).isEqualTo(123L);
        assertThatThrownBy(() -> objectMapper.readValue("{\"id\":\"abc\"}", LongInput.class))
                .isInstanceOf(InvalidFormatException.class);
    }

    @Test
    void shouldFormatLocalDateTimeAndKeepOtherJavaTimeTypesAsStrings() throws Exception {
        TimeFixture fixture = new TimeFixture(
                LocalDateTime.of(2026, 10, 22, 12, 34, 56),
                LocalDate.of(2026, 10, 22),
                Instant.parse("2026-10-22T04:34:56Z")
        );

        JsonNode root = objectMapper.readTree(objectMapper.writeValueAsString(fixture));

        assertThat(root.get("dateTime").asText()).isEqualTo("2026-10-22 12:34:56");
        assertThat(root.get("date").asText()).isEqualTo("2026-10-22");
        assertThat(root.get("instant").asText()).isEqualTo("2026-10-22T04:34:56Z");
    }

    @ParameterizedTest
    @CsvSource({
            "2026-10-22 12:34:56,2026-10-22T12:34:56",
            "2026-10-22 12:34:56.123,2026-10-22T12:34:56.123",
            "2026-10-22T12:34:56,2026-10-22T12:34:56",
            "2026-10-22T12:34:56.123,2026-10-22T12:34:56.123"
    })
    void shouldDeserializeLocalDateTimeWithSpaceOrIsoSeparator(String raw, String expectedIso) throws Exception {
        TimeInput parsed = objectMapper.readValue("{\"dateTime\":\"" + raw + "\"}", TimeInput.class);

        assertThat(parsed.getDateTime()).isEqualTo(LocalDateTime.parse(expectedIso));
    }

    @Test
    void shouldHandleNullEmptyAndInvalidLocalDateTimeInputs() throws Exception {
        assertThat(objectMapper.readValue("{\"dateTime\":null}", TimeInput.class).getDateTime()).isNull();
        assertThat(objectMapper.readValue("{\"dateTime\":\"\"}", TimeInput.class).getDateTime()).isNull();
        assertThat(objectMapper.readValue("{\"dateTime\":[2026,10,22,12,34,56]}", TimeInput.class).getDateTime())
                .isEqualTo(LocalDateTime.of(2026, 10, 22, 12, 34, 56));
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-date", "2026-10-22 99:00:00", "2026-10-22T99:00:00", "2026/10/22 12:00:00"})
    void shouldRejectInvalidLocalDateTimeStrings(String invalid) {
        assertThatThrownBy(() -> objectMapper.readValue("{\"dateTime\":\"" + invalid + "\"}", TimeInput.class))
                .isInstanceOf(InvalidFormatException.class);
    }

    @Test
    void shouldOmitNullPojoFieldsByDefaultWhileHonoringAlwaysContractAndMapNullEntries() throws Exception {
        // 1. 普通 POJO 默认省略 null 字段
        JsonNode nested = objectMapper.readTree(objectMapper.writeValueAsString(new NestedVo(1L, 2L, null)));
        assertThat(nested.has("nullableId")).isFalse();

        // 2. Result<T> 显式输出 data:null，但不覆盖内部普通 VO 的 null 省略策略
        JsonNode emptyResult = objectMapper.readTree(objectMapper.writeValueAsString(Result.success("ok")));
        assertThat(emptyResult.has("data")).isTrue();
        assertThat(emptyResult.get("data").isNull()).isTrue();

        JsonNode wrappedResult = objectMapper.readTree(
                objectMapper.writeValueAsString(Result.success("ok", new NestedVo(1L, 2L, null))));
        assertThat(wrappedResult.get("data").get("id").asText()).isEqualTo("1");
        assertThat(wrappedResult.get("data").has("nullableId")).isFalse();

        // 3. 显式声明 @JsonInclude(ALWAYS) 的通知与版本契约输出 null 键，且 @JsonLongIdString 的 null 值输出 JSON null
        NotificationSourceVO source = new NotificationSourceVO(
                null, null, 20L, "项目", new NotificationTaskSlotVO("翻译", 1, 2, null),
                null, null, null, null, null, null);
        NotificationVO notification = new NotificationVO(
                10L, "TASK_READY", 30L, LocalDateTime.of(2026, 10, 22, 12, 0, 0), null, source, null,
                "任务可提交", "项目已就绪", null, null);
        JsonNode notificationJson = objectMapper.readTree(objectMapper.writeValueAsString(notification));
        assertThat(notificationJson.get("id").asText()).isEqualTo("10");
        assertThat(notificationJson.has("readAt")).isTrue();
        assertThat(notificationJson.get("readAt").isNull()).isTrue();
        assertThat(notificationJson.has("thumbnailUrl")).isTrue();
        assertThat(notificationJson.get("thumbnailUrl").isNull()).isTrue();
        assertThat(notificationJson.has("targetPath")).isTrue();
        assertThat(notificationJson.get("targetPath").isNull()).isTrue();
        assertThat(notificationJson.has("avatarFallback")).isTrue();
        assertThat(notificationJson.get("avatarFallback").isNull()).isTrue();
        assertThat(notificationJson.get("source").has("projectId")).isTrue();
        assertThat(notificationJson.get("source").get("projectId").isNull()).isTrue();
        assertThat(notificationJson.get("source").get("itemId").asText()).isEqualTo("20");
        assertThat(notificationJson.get("source").get("taskSlot").has("serialStep")).isTrue();
        assertThat(notificationJson.get("source").get("taskSlot").get("serialStep").isNull()).isTrue();

        ProductReleaseCurrentVO currentRelease = new ProductReleaseCurrentVO(null, 3);
        JsonNode releaseJson = objectMapper.readTree(objectMapper.writeValueAsString(currentRelease));
        assertThat(releaseJson.has("release")).isTrue();
        assertThat(releaseJson.get("release").isNull()).isTrue();
        assertThat(releaseJson.get("olderCount").asInt()).isEqualTo(3);

        // 4. Map 中的显式 null 条目保留（Webhook 信封、PATCH 用户配置删键等）
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", "evt_1");
        envelope.put("actor", null);
        JsonNode mapJson = objectMapper.readTree(objectMapper.writeValueAsString(envelope));
        assertThat(mapJson.has("actor")).isTrue();
        assertThat(mapJson.get("actor").isNull()).isTrue();
    }

    @Test
    void shouldMatchGoldenWireJsonContractsAcrossMajorUpgrades() throws Exception {
        ContainerVo container = new ContainerVo(
                9007199254740993L,
                88L,
                100L,
                new RecordVo(9007199254740994L, 42L, "rec"),
                new NestedVo(9007199254740993L, 7L, null),
                List.of(new NestedVo(9007199254740993L, 7L, null)),
                Arrays.asList(9007199254740993L, null, 2L),
                "keep"
        );
        String resultJson = objectMapper.writeValueAsString(Result.success("操作成功", container));
        String expectedResultJson = """
                {
                  "code": 0,
                  "msg": "操作成功",
                  "data": {
                    "id": "9007199254740993",
                    "primitiveId": "88",
                    "count": 100,
                    "record": {
                      "id": "9007199254740994",
                      "count": 42,
                      "name": "rec"
                    },
                    "nested": {
                      "id": "9007199254740993",
                      "plain": 7
                    },
                    "nestedList": [
                      {
                        "id": "9007199254740993",
                        "plain": 7
                      }
                    ],
                    "idList": ["9007199254740993", null, "2"],
                    "nonLongAnnotated": "keep"
                  }
                }
                """;
        assertThat(objectMapper.readTree(resultJson))
                .isEqualTo(objectMapper.readTree(expectedResultJson));

        Map<String, Object> webhookEnvelope = new LinkedHashMap<>();
        webhookEnvelope.put("eventId", "evt_100");
        webhookEnvelope.put("status", ProjectStatus.IN_PROGRESS);
        webhookEnvelope.put("occurredAt", LocalDateTime.of(2026, 12, 17, 9, 30, 0));
        webhookEnvelope.put("actor", null);
        String webhookJson = objectMapper.writeValueAsString(webhookEnvelope);
        String expectedWebhookJson = """
                {
                  "eventId": "evt_100",
                  "status": "进行中",
                  "occurredAt": "2026-12-17 09:30:00",
                  "actor": null
                }
                """;
        assertThat(objectMapper.readTree(webhookJson))
                .isEqualTo(objectMapper.readTree(expectedWebhookJson));
    }

    @Test
    void shouldPreserveFieldDefaultsAndDeclarationOrderInJackson3() {
        DefaultedInput parsed = objectMapper.readValue("{}", DefaultedInput.class);
        assertThat(parsed.getPageNum()).isEqualTo(1);
        assertThat(parsed.getPageSize()).isEqualTo(20);
        assertThat(objectMapper.writeValueAsString(Result.success("ok", "val")))
                .isEqualTo("{\"code\":0,\"msg\":\"ok\",\"data\":\"val\"}");
    }

    @Test
    void shouldPreserveProjectStatusAndCodeEnumContracts() throws Exception {
        assertThat(objectMapper.writeValueAsString(ProjectStatus.IN_PROGRESS)).isEqualTo("\"进行中\"");
        assertThat(objectMapper.writeValueAsString(ProjectStatus.COMPLETED)).isEqualTo("\"已完成\"");
        assertThat(objectMapper.writeValueAsString(ProjectStatus.ARCHIVED)).isEqualTo("\"已归档\"");
        assertThat(objectMapper.readValue("\"已完成\"", ProjectStatus.class)).isEqualTo(ProjectStatus.COMPLETED);
        assertThat(objectMapper.readValue("\"已归档\"", ProjectStatus.class)).isEqualTo(ProjectStatus.ARCHIVED);

        assertThat(objectMapper.writeValueAsString(Status.ENABLED)).isEqualTo("\"ENABLED\"");
        assertThat(objectMapper.readValue("\"DISABLED\"", Status.class)).isEqualTo(Status.DISABLED);

        assertThatThrownBy(() -> objectMapper.readValue("\"INVALID\"", ProjectStatus.class))
                .isInstanceOfSatisfying(InvalidFormatException.class,
                        ex -> assertThat(ex.getTargetType()).isEqualTo(ProjectStatus.class));
        assertThatThrownBy(() -> objectMapper.readValue("\"INVALID\"", Status.class))
                .isInstanceOfSatisfying(InvalidFormatException.class,
                        ex -> assertThat(ex.getTargetType()).isEqualTo(Status.class));
    }

    @Test
    void shouldWrapPlainStringAndNullableObjectControllerReturnsWithDefaultConverterOrder() throws Exception {
        AdminManagementService adminService = mock(AdminManagementService.class);
        CurrentUserContext currentUserContext = mock(CurrentUserContext.class);
        when(currentUserContext.getAdminId()).thenReturn(1L);
        when(adminService.create(any(), eq(1L))).thenReturn(9007199254740993L);

        OpenWriteCommandService openWriteCommandService = mock(OpenWriteCommandService.class);
        OpenTaskCommandService openTaskCommandService = mock(OpenTaskCommandService.class);
        when(openWriteCommandService.execute(any(), any())).thenReturn(null);

        JacksonJsonHttpMessageConverter jacksonConverter = new JacksonJsonHttpMessageConverter(objectMapper);
        assertThat(jacksonConverter.canWrite(Object.class, MediaType.APPLICATION_JSON)).isTrue();
        assertThat(objectMapper.writeValueAsString(new Object())).isEqualTo("{}");

        HttpMessageConverter<?>[] defaultOrderConverters = new HttpMessageConverter<?>[]{
                new ByteArrayHttpMessageConverter(),
                new StringHttpMessageConverter(StandardCharsets.UTF_8),
                jacksonConverter
        };
        HandlerMethodArgumentResolver openPrincipalResolver = new HandlerMethodArgumentResolver() {
            @Override
            public boolean supportsParameter(MethodParameter parameter) {
                return OpenApiPrincipal.class.isAssignableFrom(parameter.getParameterType());
            }

            @Override
            public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                          NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
                return new OpenApiPrincipal(1L, 10L, 100L);
            }
        };
        MockMvc mvc = MockMvcBuilders.standaloneSetup(
                        new AdminController(adminService, currentUserContext),
                        new OpenTaskCommandController(openWriteCommandService, openTaskCommandService))
                .setCustomArgumentResolvers(openPrincipalResolver)
                .setControllerAdvice(new ResultResponseBodyAdvice(
                        new ApiResultMetrics(OpenTelemetry.noop()), objectMapper))
                .setMessageConverters(defaultOrderConverters)
                .build();

        // 1. 返回 String 的接口在默认转换器顺序（StringHttpMessageConverter 在前）下返回 JSON Result 且 Content-Type 为 application/json
        mvc.perform(post("/admin/admins/")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin01\",\"password\":\"Abc12345\"}"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(ResultCode.SUCCESS.getCode()))
                .andExpect(jsonPath("$.msg").value("创建成功"))
                .andExpect(jsonPath("$.data").value("9007199254740993"));

        mvc.perform(post("/admin/admins/")
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin01\",\"password\":\"Abc12345\"}"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(ResultCode.SUCCESS.getCode()))
                .andExpect(jsonPath("$.msg").value("创建成功"))
                .andExpect(jsonPath("$.data").value("9007199254740993"));

        // 2. 声明返回 Object 且运行时返回 null 的接口（如开放面 abandon）同样进入 ResultResponseBodyAdvice 并输出 data:null
        String abandonBody = mvc.perform(post("/open/v1/tasks/1/abandon")
                        .header(OpenApiConstants.IDEMPOTENCY_KEY_HEADER, "idem-1")
                        .requestAttr(OpenApiConstants.BODY_HASH_ATTRIBUTE, "hash-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":1}"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode abandonJson = objectMapper.readTree(abandonBody);
        assertThat(abandonJson.get("code").asInt()).isEqualTo(ResultCode.SUCCESS.getCode());
        assertThat(abandonJson.get("msg").asText()).isEqualTo(ResultCode.SUCCESS.getMsg());
        assertThat(abandonJson.has("data")).isTrue();
        assertThat(abandonJson.get("data").isNull()).isTrue();

        // 3. 默认顺序下 StringHttpMessageConverter 在 Jackson 之前，保证 MCP 等按 String.class 读取 application/json 请求体成功
        String rawRpc = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\"}";
        MockHttpInputMessage rpcInput = new MockHttpInputMessage(rawRpc.getBytes(StandardCharsets.UTF_8));
        rpcInput.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        HttpMessageConverter<?> firstStringReader = Arrays.stream(defaultOrderConverters)
                .filter(c -> c.canRead(String.class, MediaType.APPLICATION_JSON))
                .findFirst()
                .orElseThrow();
        assertThat(firstStringReader).isInstanceOf(StringHttpMessageConverter.class);
        assertThat(((StringHttpMessageConverter) firstStringReader).read(String.class, rpcInput)).isEqualTo(rawRpc);
    }

    @Data
    @AllArgsConstructor
    private static class ContainerVo {
        @JsonLongIdString
        private Long id;
        @JsonLongIdString
        private long primitiveId;
        private Long count;
        private RecordVo record;
        private NestedVo nested;
        private List<NestedVo> nestedList;
        @JsonLongIdString
        private List<Long> idList;
        @JsonLongIdString
        private String nonLongAnnotated;
    }

    @Data
    @AllArgsConstructor
    private static class NestedVo {
        @JsonLongIdString
        private Long id;
        private Long plain;
        @JsonLongIdString
        private Long nullableId;
    }

    private record RecordVo(@JsonLongIdString Long id, Long count, String name) {
    }

    @Data
    @NoArgsConstructor
    private static class LongInput {
        private Long id;
    }

    @Data
    @AllArgsConstructor
    private static class TimeFixture {
        private LocalDateTime dateTime;
        private LocalDate date;
        private Instant instant;
    }

    @Data
    @NoArgsConstructor
    private static class TimeInput {
        private LocalDateTime dateTime;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    private static class DefaultedInput {
        private Integer pageNum = 1;
        private Integer pageSize = 20;
    }
}
