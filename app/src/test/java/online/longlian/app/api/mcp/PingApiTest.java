package online.longlian.app.api.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import online.longlian.app.api.BaseApiTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

public class PingApiTest extends BaseApiTest {

    private static final String ENDPOINT = "/mcp";
    private static final String ACCEPT = "application/json, text/event-stream";
    private static final String PROTOCOL_VERSION = "2025-03-26";
    private final List<Session> sessions = new ArrayList<>();

    @AfterEach
    void closeSessions() {
        try {
            for (Session session : sessions) {
                sessionRequest(session).delete(ENDPOINT).then().statusCode(200);
            }
        } finally {
            sessions.clear();
        }
    }

    // 没有组织的普通用户也能初始化 MCP，响应必须是原生 JSON-RPC 而不是 REST Result。
    @Test
    void shouldInitializeWithoutOrganizationAndWithoutRestWrapper() {
        String token = createUserToken();
        Response response = initialize(token);
        JsonNode envelope = rpcResponse(response, 1);
        JsonNode result = envelope.get("result");

        assertThat(result.get("protocolVersion").asText()).isEqualTo(PROTOCOL_VERSION);
        assertThat(result.get("serverInfo").get("name").asText()).isEqualTo("longlian-oa");
        assertThat(result.get("capabilities").has("tools")).isTrue();
        assertThat(response.header("Mcp-Session-Id")).isNotBlank();
        sessions.add(new Session(token, response.header("Mcp-Session-Id"), PROTOCOL_VERSION));
    }

    // 列表只能暴露业务工具 ping，且 schema 不能要求组织或其他参数。
    @Test
    void shouldListOnlyPingWithNoArguments() {
        Session session = createSession();
        JsonNode result = rpcResponse(send(session, 2, "tools/list", Map.of()), 2)
                .get("result");

        assertThat(result.get("tools")).hasSize(1);
        JsonNode tool = result.get("tools").get(0);
        assertThat(tool.get("name").asText()).isEqualTo("ping");
        JsonNode schema = tool.get("inputSchema");
        assertThat(schema.get("type").asText()).isEqualTo("object");
        assertThat(schema.get("properties")).isEmpty();
        if (schema.has("required")) {
            assertThat(schema.get("required")).isEmpty();
        }
    }

    // 空参数调用工具必须得到文本 pong，不能被统一响应增强包装成 Result。
    @Test
    void shouldCallPingAndReturnPongWithoutRestWrapper() {
        Session session = createSession();
        JsonNode result = rpcResponse(send(session, 2, "tools/call",
                Map.of("name", "ping", "arguments", Map.of())), 2).get("result");

        assertThat(result.path("isError").asBoolean(false)).isFalse();
        assertThat(result.get("content")).hasSize(1);
        JsonNode content = result.get("content").get(0);
        assertThat(content.get("type").asText()).isEqualTo("text");
        assertThat(content.get("text").asText()).isEqualTo("pong");
        assertThat(result.has("code")).isFalse();
        assertThat(result.has("msg")).isFalse();
        assertThat(result.has("data")).isFalse();
    }

    // JSON-RPC ping 是协议探活，只返回空对象，不能误路由为返回 pong 的同名工具。
    @Test
    void shouldKeepProtocolPingSeparateFromToolPing() {
        Session session = createSession();
        JsonNode envelope = rpcResponse(send(session, 2, "ping", Map.of()), 2);

        assertThat(envelope.get("result")).isEmpty();
        JsonNode toolResult = rpcResponse(send(session, 3, "tools/call",
                Map.of("name", "ping", "arguments", Map.of())), 3).get("result");
        assertThat(toolResult.get("content").get(0).get("text").asText())
                .isEqualTo("pong");
    }

    // MCP 使用协议层 HTTP 401，不受 REST 资源查找和响应包装影响。
    @Test
    void shouldRejectInitializeWithoutToken() {
        request().accept(ACCEPT).body(initializeRequest()).post(ENDPOINT)
                .then().statusCode(401).body(equalTo(""));
    }

    // 无效 Bearer 令牌不能产生 MCP 会话。
    @Test
    void shouldRejectInitializeWithInvalidToken() {
        authRequest("invalid-token").accept(ACCEPT).body(initializeRequest()).post(ENDPOINT)
                .then().statusCode(401).body(equalTo(""));
    }

    // 已建立的 MCP 会话不能代替用户凭据，每次工具调用都必须认证。
    @Test
    void shouldRejectToolCallWithSessionButWithoutToken() {
        Session session = createSession();
        request().accept(ACCEPT)
                .header("Mcp-Session-Id", session.id())
                .header("MCP-Protocol-Version", session.protocolVersion())
                .body(Map.of("jsonrpc", "2.0", "id", 2, "method", "tools/call",
                        "params", Map.of("name", "ping", "arguments", Map.of())))
                .post(ENDPOINT).then().statusCode(401).body(equalTo(""));
    }

    // 即使会话有效，无效令牌也不能继续执行工具。
    @Test
    void shouldRejectToolCallWithSessionAndInvalidToken() {
        Session session = createSession();
        authRequest("invalid-token").accept(ACCEPT)
                .header("Mcp-Session-Id", session.id())
                .header("MCP-Protocol-Version", session.protocolVersion())
                .body(Map.of("jsonrpc", "2.0", "id", 2, "method", "tools/call",
                        "params", Map.of("name", "ping", "arguments", Map.of())))
                .post(ENDPOINT).then().statusCode(401).body(equalTo(""));
    }

    private String createUserToken() {
        createTestUser(90001L, "mcp_user", "123456", "mcp_user@example.com");
        return loginAs("mcp_user", "123456");
    }

    private Map<String, Object> initializeRequest() {
        return Map.of("jsonrpc", "2.0", "id", 1, "method", "initialize", "params", Map.of(
                "protocolVersion", PROTOCOL_VERSION,
                "capabilities", Map.of(),
                "clientInfo", Map.of("name", "ping-api-test", "version", "1.0")));
    }

    private Response initialize(String token) {
        return authRequest(token).accept(ACCEPT).body(initializeRequest()).post(ENDPOINT);
    }

    private Session createSession() {
        String token = createUserToken();
        Response response = initialize(token);
        JsonNode result = rpcResponse(response, 1).get("result");
        String sessionId = response.header("Mcp-Session-Id");
        assertThat(sessionId).isNotBlank();
        assertThat(result.get("protocolVersion").asText()).isEqualTo(PROTOCOL_VERSION);
        Session session = new Session(token, sessionId, result.get("protocolVersion").asText());
        sessions.add(session);
        sessionRequest(session)
                .body(Map.of("jsonrpc", "2.0", "method", "notifications/initialized"))
                .post(ENDPOINT).then().statusCode(202);
        return session;
    }

    private RequestSpecification sessionRequest(Session session) {
        return authRequest(session.token()).accept(ACCEPT)
                .header("Mcp-Session-Id", session.id())
                .header("MCP-Protocol-Version", session.protocolVersion());
    }

    private Response send(Session session, int id, String method, Map<String, Object> params) {
        return sessionRequest(session)
                .body(Map.of("jsonrpc", "2.0", "id", id, "method", method, "params", params))
                .post(ENDPOINT);
    }

    private JsonNode rpcResponse(Response response, int id) {
        response.then().statusCode(200);
        String body = response.asString();
        JsonNode envelope;
        if (response.contentType().startsWith("text/event-stream")) {
            // Streamable HTTP 可返回 SSE；按事件拼接 data 行，不把 SSE 外壳当 JSON 解析。
            envelope = null;
            for (String event : body.replace("\r\n", "\n").split("\n\n")) {
                String data = event.lines().filter(line -> line.startsWith("data:"))
                        .map(line -> line.substring(5).stripLeading()).collect(Collectors.joining("\n"));
                if (!data.isBlank()) {
                    JsonNode candidate = readJson(data);
                    if (candidate.has("id") && candidate.get("id").isInt() && candidate.get("id").asInt() == id) {
                        envelope = candidate;
                        break;
                    }
                }
            }
        } else {
            assertThat(response.contentType()).startsWith("application/json");
            envelope = readJson(body);
        }
        assertThat(envelope).as("JSON-RPC response for id %s: %s", id, body).isNotNull();
        assertThat(envelope.get("jsonrpc").asText()).isEqualTo("2.0");
        assertThat(envelope.get("id").asInt()).isEqualTo(id);
        assertThat(envelope.has("result")).isTrue();
        assertThat(envelope.has("error")).isFalse();
        assertThat(envelope.has("code")).isFalse();
        assertThat(envelope.has("msg")).isFalse();
        assertThat(envelope.has("data")).isFalse();
        return envelope;
    }

    private record Session(String token, String id, String protocolVersion) {
    }
}
