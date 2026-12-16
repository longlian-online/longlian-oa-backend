package online.longlian.app.common.config;

import online.longlian.app.pojo.bo.common.LoginSessionCacheBO;
import online.longlian.common.enumeration.Status;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.RedisSerializer;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class RedisConfigTest {

    @SuppressWarnings("unchecked")
    @Test
    void shouldRoundTripLoginSessionCacheAndReadLegacyJackson2Payload() {
        RedisTemplate<String, Object> template = new RedisConfig().redisTemplate(mock(RedisConnectionFactory.class));
        RedisSerializer<Object> serializer = (RedisSerializer<Object>) template.getValueSerializer();
        assertThat(serializer).isNotNull();

        LoginSessionCacheBO original = LoginSessionCacheBO.builder()
                .userId(1001L)
                .username("alice")
                .email("alice@example.com")
                .status(Status.ENABLED)
                .build();

        byte[] serialized = serializer.serialize(original);
        assertThat(serialized).isNotNull();

        Object restored = serializer.deserialize(serialized);
        assertThat(restored).isInstanceOf(LoginSessionCacheBO.class);
        assertThat(restored).isEqualTo(original);

        // 兼容升级前由 Jackson 2 GenericJackson2JsonRedisSerializer 写入 Redis 的存量登录缓存
        String legacyJackson2Json = """
                {"@class":"online.longlian.app.pojo.bo.common.LoginSessionCacheBO","userId":1001,"username":"alice","email":"alice@example.com","status":"ENABLED"}""";
        Object fromLegacy = serializer.deserialize(legacyJackson2Json.getBytes(StandardCharsets.UTF_8));
        assertThat(fromLegacy).isEqualTo(original);
    }
}
