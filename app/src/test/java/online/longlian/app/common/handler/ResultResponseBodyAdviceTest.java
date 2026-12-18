package online.longlian.app.common.handler;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import io.opentelemetry.api.OpenTelemetry;
import online.longlian.app.common.annotation.NotWrap;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.config.JacksonConfig;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.metrics.ApiResultMetrics;
import online.longlian.app.common.metrics.ResultMetricCapture;
import online.longlian.app.common.result.Result;
import online.longlian.app.common.result.ResultCode;
import online.longlian.common.enumeration.ProjectStatus;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.ControllerAdviceBean;
import org.springframework.web.servlet.HandlerMapping;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ResultResponseBodyAdviceTest {

    private final JsonMapper objectMapper = JacksonConfig.createObjectMapper();
    private final ResultResponseBodyAdvice advice =
            new ResultResponseBodyAdvice(new ApiResultMetrics(OpenTelemetry.noop()), objectMapper);

    @Test
    void shouldWrapValueWithAnnotatedMessage() throws Exception {
        MethodParameter parameter = methodParameter("message");

        Object result = advice.beforeBodyWrite("完成", parameter, MediaType.APPLICATION_JSON,
                null, null, null);

        assertThat(result).isInstanceOf(Result.class);
        assertThat(((Result<?>) result).getCode()).isEqualTo(ResultCode.SUCCESS.getCode());
        assertThat(((Result<?>) result).getMsg()).isEqualTo("处理完成");
        assertThat(((Result<?>) result).getData()).isEqualTo("完成");
    }

    @Test
    void shouldWrapNullWithoutData() throws Exception {
        Object result = advice.beforeBodyWrite(null, methodParameter("empty"), MediaType.APPLICATION_JSON,
                null, null, null);

        assertThat(result).isInstanceOf(Result.class);
        assertThat(((Result<?>) result).getMsg()).isEqualTo(ResultCode.SUCCESS.getMsg());
        assertThat(((Result<?>) result).getData()).isNull();
    }

    @Test
    void shouldKeepExistingResult() throws Exception {
        Result<Void> existing = Result.success("已完成");

        Object result = advice.beforeBodyWrite(existing, methodParameter("empty"), MediaType.APPLICATION_JSON,
                null, null, null);

        assertThat(result).isSameAs(existing);
    }

    @Test
    void shouldRecordExistingFailureCodeAndRouteTemplate() throws Exception {
        try (ResultMetricCapture capture = ResultMetricCapture.open()) {
            ResultResponseBodyAdvice recording = new ResultResponseBodyAdvice(capture.metrics(), objectMapper);
            MockHttpServletRequest servletRequest = new MockHttpServletRequest("GET", "/app/projects/99");
            servletRequest.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/app/projects/{projectId}");
            Result<Void> existing = Result.fail(ResultCode.FAIL);

            Object result = recording.beforeBodyWrite(existing, methodParameter("empty"), MediaType.APPLICATION_JSON,
                    null, new ServletServerHttpRequest(servletRequest), null);

            assertThat(result).isSameAs(existing);
            assertThat(capture.count(ResultCode.FAIL.getCode(), "/app/projects/{projectId}")).isEqualTo(1);
            assertThat(capture.count(ResultCode.FAIL.getCode(), "/app/projects/99")).isZero();
        }
    }

    @Test
    void shouldRecordSuccessWhenWrapping() throws Exception {
        try (ResultMetricCapture capture = ResultMetricCapture.open()) {
            ResultResponseBodyAdvice recording = new ResultResponseBodyAdvice(capture.metrics(), objectMapper);

            recording.beforeBodyWrite("完成", methodParameter("message"), MediaType.APPLICATION_JSON,
                    null, null, null);

            assertThat(capture.count(ResultCode.SUCCESS.getCode(), ApiResultMetrics.UNMATCHED_ROUTE)).isEqualTo(1);
        }
    }

    @Test
    void shouldSerializeResultAsJsonStringWhenStringConverterSelected() throws Exception {
        MockHttpServletResponse servletResponse = new MockHttpServletResponse();
        ServletServerHttpResponse response = new ServletServerHttpResponse(servletResponse);

        Object result = advice.beforeBodyWrite("完成", methodParameter("message"), MediaType.TEXT_PLAIN,
                StringHttpMessageConverter.class, null, response);

        assertThat(result).isEqualTo("{\"code\":0,\"msg\":\"处理完成\",\"data\":\"完成\"}");
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);

        MockHttpServletResponse nullServletResponse = new MockHttpServletResponse();
        ServletServerHttpResponse nullResponse = new ServletServerHttpResponse(nullServletResponse);
        Object nullResult = advice.beforeBodyWrite(null, methodParameter("message"), MediaType.TEXT_PLAIN,
                StringHttpMessageConverter.class, null, nullResponse);
        assertThat(nullResult).isEqualTo("{\"code\":0,\"msg\":\"处理完成\",\"data\":null}");
        assertThat(nullResponse.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
    }

    @Test
    void shouldFailLoudlyWhenStringResultSerializationThrows() throws Exception {
        ObjectMapper failingMapper = mock(ObjectMapper.class);
        when(failingMapper.writeValueAsString(any()))
                .thenThrow(new JacksonException("broken") { });
        ResultResponseBodyAdvice failingAdvice =
                new ResultResponseBodyAdvice(new ApiResultMetrics(OpenTelemetry.noop()), failingMapper);
        ServletServerHttpResponse response = new ServletServerHttpResponse(new MockHttpServletResponse());

        assertThatThrownBy(() -> failingAdvice.beforeBodyWrite("完成", methodParameter("message"),
                MediaType.TEXT_PLAIN, StringHttpMessageConverter.class, null, response))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("响应包装序列化失败");
    }


    @Test
    void shouldSkipNotWrapEndpoint() throws Exception {
        assertThat(advice.supports(methodParameter("raw"), null)).isFalse();
    }

    @Test
    void shouldSupportNormalEndpoint() throws Exception {
        assertThat(advice.supports(methodParameter("empty"), null)).isTrue();
    }

    @Test
    void shouldApplyAdviceToGlobalExceptionHandlerAndControllersOnly() {
        try (GenericApplicationContext context = new GenericApplicationContext()) {
            context.registerBean("resultResponseBodyAdvice", ResultResponseBodyAdvice.class, () -> advice);
            context.refresh();
            ControllerAdviceBean adviceBean = ControllerAdviceBean.findAnnotatedBeans(context).getFirst();

            assertThat(adviceBean.isApplicableToBeanType(GlobalExceptionHandler.class)).isTrue();
            assertThat(adviceBean.isApplicableToBeanType(online.longlian.app.controller.common.SystemController.class)).isTrue();
            assertThat(adviceBean.isApplicableToBeanType(OutsidePackageController.class)).isFalse();
        }
    }

    @Test
    void shouldRecordAppAndSystemExceptionsHandledByGlobalExceptionHandlerThroughSpringMvc() throws Exception {
        try (ResultMetricCapture capture = ResultMetricCapture.open()) {
            MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new ExceptionThrowingController())
                    .setControllerAdvice(
                            new GlobalExceptionHandler(),
                            new ResultResponseBodyAdvice(capture.metrics(), objectMapper))
                    .setMessageConverters(new JacksonJsonHttpMessageConverter(objectMapper))
                    .build();

            mockMvc.perform(get("/test/items/42/biz-error"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(ResultCode.OPERATION_FAIL.getCode()))
                    .andExpect(jsonPath("$.msg").value("操作失败，密码错误"))
                    .andExpect(jsonPath("$.data").doesNotExist());

            mockMvc.perform(get("/test/items/42/user-missing"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(ResultCode.USER_NOT_EXIT.getCode()));

            mockMvc.perform(get("/test/items/42/sys-error"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(ResultCode.FAIL.getCode()));

            assertThat(capture.count(ResultCode.OPERATION_FAIL.getCode(), "/test/items/{id}/biz-error")).isEqualTo(1);
            assertThat(capture.count(ResultCode.USER_NOT_EXIT.getCode(), "/test/items/{id}/user-missing")).isEqualTo(1);
            assertThat(capture.count(ResultCode.FAIL.getCode(), "/test/items/{id}/sys-error")).isEqualTo(1);
        }
    }

    @Test
    void shouldKeepJacksonIdEnumAndNullResultContracts() throws Exception {
        ObjectMapper objectMapper = JacksonConfig.createObjectMapper();
        String json = objectMapper.writeValueAsString(new SerializationFixture());

        assertThat(json).contains("\"id\":\"123\"");
        assertThat(objectMapper.writeValueAsString(ProjectStatus.IN_PROGRESS)).isEqualTo("\"进行中\"");
        assertThat(objectMapper.writeValueAsString(Result.success("已完成"))).contains("\"data\":null");
    }

    private MethodParameter methodParameter(String methodName) throws NoSuchMethodException {
        Method method = FixtureController.class.getDeclaredMethod(methodName);
        return new MethodParameter(method, -1);
    }

    private static class FixtureController {
        @ResponseMessage("处理完成")
        private String message() {
            return "完成";
        }

        private void empty() {
        }

        @NotWrap
        private String raw() {
            return "raw";
        }
    }


    @RestController
    private static class ExceptionThrowingController {
        @GetMapping("/test/items/{id}/biz-error")
        public String bizError(@PathVariable Long id) {
            throw new AppException(ResultCode.OPERATION_FAIL, "密码错误");
        }

        @GetMapping("/test/items/{id}/user-missing")
        public String userMissing(@PathVariable Long id) {
            throw new AppException(ResultCode.USER_NOT_EXIT);
        }

        @GetMapping("/test/items/{id}/sys-error")
        public String sysError(@PathVariable Long id) {
            throw new IllegalStateException("unexpected");
        }
    }

    private static class OutsidePackageController {
    }

    private static class SerializationFixture {
        @JsonLongIdString
        private final Long id = 123L;

        public Long getId() {
            return id;
        }
    }
}
