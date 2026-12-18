package online.longlian.app.common.handler;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.annotation.NotWrap;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.metrics.ApiResultMetrics;
import online.longlian.app.common.result.Result;
import online.longlian.app.common.result.ResultCode;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * 自动将 Controller 返回值包装为 {@link Result}，消除每个接口手动调用 Result.success() 的样板代码
 * <p>
 * 兼容策略：若 body 已是 Result 实例（如异常处理器返回的失败结果），直接返回不做二次包装；
 * 若命中 {@link StringHttpMessageConverter}（如 Controller 直接返回 {@code String}），
 * 将包装后的 {@link Result} 序列化为 JSON 字符串并声明 {@code application/json}，避免破坏 Spring Boot 默认转换器顺序。
 */
@ControllerAdvice(
        basePackages = "online.longlian.app.controller",
        assignableTypes = GlobalExceptionHandler.class
)
@RequiredArgsConstructor
public class ResultResponseBodyAdvice implements ResponseBodyAdvice<Object> {

    /** 未标注 @ResponseMessage 时的兜底消息 */
    private static final String DEFAULT_SUCCESS_MSG = ResultCode.SUCCESS.getMsg();

    private final ApiResultMetrics apiResultMetrics;
    private final ObjectMapper objectMapper;

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        if (returnType.hasMethodAnnotation(NotWrap.class)
                || returnType.getContainingClass().isAnnotationPresent(NotWrap.class)) {
            return false;
        }
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returnType,
                                   MediaType selectedContentType,
                                   Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                   ServerHttpRequest request, ServerHttpResponse response) {
        int code = body instanceof Result<?> result ? result.getCode() : ResultCode.SUCCESS.getCode();
        apiResultMetrics.record(request, code);
        if (body instanceof Result) {
            return body;
        }

        String msg = DEFAULT_SUCCESS_MSG;
        if (returnType.hasMethodAnnotation(ResponseMessage.class)) {
            ResponseMessage annotation = returnType.getMethodAnnotation(ResponseMessage.class);
            if (annotation != null) {
                msg = annotation.value();
            }
        }

        Result<Object> wrapped = body == null ? Result.success(msg) : Result.success(msg, body);
        if (selectedConverterType != null && StringHttpMessageConverter.class.isAssignableFrom(selectedConverterType)) {
            response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
            try {
                return objectMapper.writeValueAsString(wrapped);
            } catch (JsonProcessingException exception) {
                throw new IllegalStateException("响应包装序列化失败", exception);
            }
        }
        return wrapped;
    }
}
