package online.longlian.app.common.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.constants.CommonConstants;
import online.longlian.app.common.constants.OpenApiConstants;
import online.longlian.app.common.properties.OpenApiProperties;
import online.longlian.app.common.result.Result;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.common.util.Sha256Util;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

/**
 * /open/** 写请求的请求体缓存：运行在 {@link OpenApiKeyAuthFilter} 之后，仅对已认证的 OpenAPI 写请求
 * 按上限有界读取原始报文并计算 SHA-256 存入请求属性（幂等哈希），再以可重复读的包装请求继续链路。
 * 幂等哈希必须取原始报文，不能拿反序列化后的 DTO 重组。
 */
@Component
@RequiredArgsConstructor
public class OpenApiRequestBodyCachingFilter extends OncePerRequestFilter {

    private static final int READ_CHUNK_SIZE = 8192;

    private final OpenApiProperties openApiProperties;
    private final ObjectMapper objectMapper;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getServletPath().startsWith(OpenApiConstants.OPEN_PATH_PREFIX)
                || HttpMethod.GET.matches(request.getMethod())
                || HttpMethod.HEAD.matches(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof OpenApiPrincipal)) {
            filterChain.doFilter(request, response);
            return;
        }

        int maxBytes = Math.max(1, openApiProperties.getMaxRequestBodyBytes());
        if (request.getContentLengthLong() > maxBytes) {
            writePayloadTooLarge(response);
            return;
        }

        Optional<byte[]> body = readBoundedBody(request.getInputStream(), maxBytes);
        if (body.isEmpty()) {
            writePayloadTooLarge(response);
            return;
        }

        byte[] payload = body.get();
        request.setAttribute(OpenApiConstants.BODY_HASH_ATTRIBUTE, Sha256Util.sha256Hex(payload));
        filterChain.doFilter(new OpenApiCachedBodyRequestWrapper(request, payload), response);
    }

    private static Optional<byte[]> readBoundedBody(InputStream inputStream, int maxBytes) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[Math.min(READ_CHUNK_SIZE, maxBytes + 1)];
        int total = 0;
        int read;
        while ((read = inputStream.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) {
                return Optional.empty();
            }
            output.write(buffer, 0, read);
        }
        return Optional.of(output.toByteArray());
    }

    private void writePayloadTooLarge(HttpServletResponse response) throws IOException {
        response.setContentType(CommonConstants.CONTENT_TYPE);
        response.setStatus(HttpStatus.OK.value());
        response.getWriter().write(objectMapper.writeValueAsString(
                Result.fail(ResultCode.PARAM_ERROR.getCode(), "请求体大小超出限制")));
    }
}
