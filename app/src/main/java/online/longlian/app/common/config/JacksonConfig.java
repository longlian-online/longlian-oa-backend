package online.longlian.app.common.config;

import com.fasterxml.jackson.annotation.JsonInclude;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.app.common.constants.PatternConstants;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.SerializationConfig;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.cfg.ConstructorDetector;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.ext.javatime.deser.LocalDateTimeDeserializer;
import tools.jackson.databind.ext.javatime.ser.LocalDateTimeSerializer;
import tools.jackson.databind.introspect.AnnotatedMember;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.BeanPropertyWriter;
import tools.jackson.databind.ser.ValueSerializerModifier;
import tools.jackson.databind.ser.std.ToStringSerializer;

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

    private static final ValueSerializer<Object> LONG_COLLECTION_TO_STRING_SERIALIZER = new ValueSerializer<>() {
        @Override
        public void serialize(Object value, JsonGenerator gen, SerializationContext serializers) throws JacksonException {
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
    public JsonMapperBuilderCustomizer jacksonCustomizer() {
        return JacksonConfig::customize;
    }

    /** 构建与 Spring 容器完全一致的 JsonMapper，供无容器单元测试复用。 */
    public static JsonMapper createObjectMapper() {
        JsonMapper.Builder builder = JsonMapper.builder();
        customize(builder);
        return builder.build();
    }

    private static void customize(JsonMapper.Builder builder) {
        SimpleModule customModule = new SimpleModule();
        customModule.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer(LOCAL_DATE_TIME_FORMATTER));
        customModule.addDeserializer(LocalDateTime.class, new FlexibleLocalDateTimeDeserializer());
        customModule.setSerializerModifier(new ValueSerializerModifier() {
            @Override
            public List<BeanPropertyWriter> changeProperties(
                    SerializationConfig config,
                    BeanDescription.Supplier beanDescRef,
                    List<BeanPropertyWriter> beanProperties
            ) {
                BeanDescription beanDesc = beanDescRef.get();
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

        builder.disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS);
        builder.disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);
        builder.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        // 保持 Jackson 2 字段声明顺序与无参构造器优先策略，避免含 @NoArgsConstructor + @AllArgsConstructor 的 DTO/BO 默认值被 null 覆盖
        builder.disable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY);
        builder.constructorDetector(ConstructorDetector.DEFAULT.withAllowImplicitWithDefaultConstructor(false));
        builder.addModule(customModule);
        builder.changeDefaultPropertyInclusion(ignored ->
                JsonInclude.Value.construct(JsonInclude.Include.NON_NULL, JsonInclude.Include.ALWAYS));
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
        public LocalDateTime deserialize(JsonParser parser, DeserializationContext context) throws JacksonException {
            if (parser.hasToken(JsonToken.VALUE_STRING)) {
                String text = parser.getString().trim();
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
