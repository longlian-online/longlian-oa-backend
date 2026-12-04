package online.longlian.app.common.handler;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.opentelemetry.api.OpenTelemetry;
import online.longlian.app.common.annotation.NotWrap;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.config.JacksonConfig;
import online.longlian.app.common.metrics.ApiResultMetrics;
import online.longlian.app.common.metrics.ResultMetricCapture;
import online.longlian.app.common.result.Result;
import online.longlian.app.common.result.ResultCode;
import online.longlian.common.enumeration.ProjectStatus;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ResultResponseBodyAdviceTest {

    private final ObjectMapper objectMapper = JacksonConfig.createObjectMapper();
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
                .thenThrow(new JsonProcessingException("broken") { });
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


    private static class SerializationFixture {
        @JsonLongIdString
        private final Long id = 123L;

        public Long getId() {
            return id;
        }
    }
}
