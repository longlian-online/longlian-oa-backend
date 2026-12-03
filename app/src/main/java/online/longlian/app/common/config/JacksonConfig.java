package online.longlian.app.common.config;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.introspect.AnnotatedMember;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateTimeDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.app.common.constants.PatternConstants;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.util.Collection;
import java.util.List;

@Configuration
public class JacksonConfig {

    private static final DateTimeFormatter LOCAL_DATE_TIME_FORMATTER =
            DateTimeFormatter.ofPattern(PatternConstants.TIME_PATTERN);

    private static final DateTimeFormatter SPACE_LOCAL_DATE_TIME_PARSER = new DateTimeFormatterBuilder()
            .append(DateTimeFormatter.ISO_LOCAL_DATE)
            .appendLiteral(' ')
            .append(DateTimeFormatter.ISO_LOCAL_TIME)
            .toFormatter();

    private static final JsonSerializer<Object> LONG_COLLECTION_TO_STRING_SERIALIZER = new JsonSerializer<>() {
        @Override
        public void serialize(Object value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
            Collection<?> items = (Collection<?>) value;
            gen.writeStartArray();
            for (Object item : items) {
                if (item == null) {
                    gen.writeNull();
                } else {
                    gen.writeString(item.toString());
                }
            }
            gen.writeEndArray();
        }
    };

    /**
     * 统一应用 JSON 序列化/反序列化策略：
     * - POJO/Record 属性默认省略 null（需显式输出 null 的契约由类级 @JsonInclude(ALWAYS) 声明），
     *   Map 条目保留显式 null（兼容 Webhook 信封、用户配置 merge-patch 等动态 JSON 结构）；
     * - LocalDateTime 统一输出 yyyy-MM-dd HH:mm:ss，反序列化同时兼容空格与 ISO-8601 'T' 分隔符；
     * - 标注 @JsonLongIdString 的 Long / Collection&lt;Long&gt; 字段序列化为 JSON 字符串。
     */
    @Bean
    public Jackson2ObjectMapperBuilderCustomizer jacksonCustomizer() {
        return JacksonConfig::customize;
    }

    /** 构建与 Spring 容器完全一致的 ObjectMapper，供无容器单元测试复用。 */
    public static ObjectMapper createObjectMapper() {
        Jackson2ObjectMapperBuilder builder = new Jackson2ObjectMapperBuilder();
        new JacksonConfig().jacksonCustomizer().customize(builder);
        return builder.build();
    }

    private static void customize(Jackson2ObjectMapperBuilder builder) {
        SimpleModule longIdModule = new SimpleModule();
        longIdModule.setSerializerModifier(new BeanSerializerModifier() {
            @Override
            public List<BeanPropertyWriter> changeProperties(
                    SerializationConfig config,
                    BeanDescription beanDesc,
                    List<BeanPropertyWriter> beanProperties
            ) {
                for (BeanPropertyWriter writer : beanProperties) {
                    if (!hasJsonLongIdString(writer, beanDesc)) {
                        continue;
                    }
                    if (isLongType(writer.getType())) {
                        writer.assignSerializer(ToStringSerializer.instance);
                    } else if (isLongCollectionType(writer.getType())) {
                        writer.assignSerializer(LONG_COLLECTION_TO_STRING_SERIALIZER);
                    }
                }
                return beanProperties;
            }
        });

        builder.featuresToDisable(
                SerializationFeature.WRITE_DATES_AS_TIMESTAMPS,
                SerializationFeature.FAIL_ON_EMPTY_BEANS,
                DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES
        );
        builder.serializers(new LocalDateTimeSerializer(LOCAL_DATE_TIME_FORMATTER));
        builder.deserializers(new FlexibleLocalDateTimeDeserializer());
        builder.modulesToInstall(longIdModule);
        builder.postConfigurer(mapper -> mapper.setDefaultPropertyInclusion(
                JsonInclude.Value.construct(JsonInclude.Include.NON_NULL, JsonInclude.Include.ALWAYS)));
    }

    private static boolean isLongType(JavaType type) {
        Class<?> rawClass = type.getRawClass();
        return Long.class.equals(rawClass) || Long.TYPE.equals(rawClass);
    }

    private static boolean isLongCollectionType(JavaType type) {
        return type.isCollectionLikeType()
                && type.getContentType() != null
                && Long.class.equals(type.getContentType().getRawClass());
    }

    private static boolean hasJsonLongIdString(BeanPropertyWriter writer, BeanDescription beanDesc) {
        return writer.getAnnotation(JsonLongIdString.class) != null
                || beanDesc.findProperties().stream()
                .filter(property -> writer.getName().equals(property.getName()))
                .anyMatch(property -> hasJsonLongIdString(property.getField())
                        || hasJsonLongIdString(property.getGetter())
                        || hasJsonLongIdString(property.getConstructorParameter()));
    }

    private static boolean hasJsonLongIdString(AnnotatedMember member) {
        return member != null && member.hasAnnotation(JsonLongIdString.class);
    }

    private static final class FlexibleLocalDateTimeDeserializer extends LocalDateTimeDeserializer {

        FlexibleLocalDateTimeDeserializer() {
            super(LOCAL_DATE_TIME_FORMATTER);
        }

        @Override
        public LocalDateTime deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (parser.hasToken(JsonToken.VALUE_STRING)) {
                String text = parser.getText().trim();
                if (text.isEmpty()) {
                    return super.deserialize(parser, context);
                }
                try {
                    if (text.indexOf(' ') > 0) {
                        return LocalDateTime.parse(text, SPACE_LOCAL_DATE_TIME_PARSER);
                    }
                    if (text.indexOf('T') > 0) {
                        return LocalDateTime.parse(text, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
                    }
                } catch (DateTimeParseException exception) {
                    throw context.weirdStringException(text, LocalDateTime.class,
                            "时间格式无效，期望 " + PatternConstants.TIME_PATTERN);
                }
            }
            return super.deserialize(parser, context);
        }
    }
}
