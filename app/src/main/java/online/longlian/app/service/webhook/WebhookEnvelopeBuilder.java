package online.longlian.app.service.webhook;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.infra.outbox.OutboxPermanentException;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.pojo.bo.common.ResourceReadUrlExpiryBO;
import online.longlian.app.pojo.entity.DomainEvent;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Webhook 事件信封构造器：按领域事件装配标准 JSON 正文，并为企划封面实时签发 7 天预签名链接。
 */
@Component
@RequiredArgsConstructor
public class WebhookEnvelopeBuilder {

    private static final long COVER_URL_TTL_SECONDS = Duration.ofDays(7).toSeconds();
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private final ResourceService resourceService;
    private final ObjectMapper objectMapper;

    public String buildEnvelopeJson(DomainEvent event) {
        Map<String, Object> data = parseJsonMap(event.getPayload());
        signProjectCoverIfPresent(data);
        signSubmissionFilesIfPresent(data);

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", "evt_" + event.getId());
        envelope.put("eventType", event.getEventType());
        envelope.put("occurredAt", TIME_FORMATTER.format(event.getOccurredAt()));
        envelope.put("orgId", Long.toString(event.getOrgId()));
        if (event.getActorId() != null) {
            Map<String, Object> actor = new LinkedHashMap<>();
            actor.put("userId", Long.toString(event.getActorId()));
            actor.put("nickname", event.getActorNickname());
            envelope.put("actor", actor);
        } else {
            envelope.put("actor", null);
        }
        envelope.put("data", data);

        try {
            return objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException exception) { // skipcq: TCV-001 信封为 Map<String, Object> 标量结构
            throw new IllegalStateException("Webhook 事件信封序列化失败", exception); // skipcq: TCV-001
        }
    }

    @SuppressWarnings("unchecked")
    private void signProjectCoverIfPresent(Map<String, Object> data) {
        Object projectObj = data.get("project");
        if (projectObj instanceof Map<?, ?> rawProject) {
            applyCoverSignature((Map<String, Object>) rawProject);
            return;
        }
        if (data.containsKey("coverFileId")) {
            applyCoverSignature(data);
        }
    }

    private void applyCoverSignature(Map<String, Object> target) {
        Long coverFileId = parseLong(target.remove("coverFileId"));
        applySignedUrl(target, coverFileId, "coverUrl", "coverUrlExpireAt");
    }

    @SuppressWarnings("unchecked")
    private void signSubmissionFilesIfPresent(Map<String, Object> data) {
        Object fieldsObj = data.get("fields");
        if (!(fieldsObj instanceof List<?> fields)) {
            return;
        }
        for (Object item : fields) {
            if (!(item instanceof Map<?, ?> fieldMap)) {
                continue;
            }
            Object fileObj = fieldMap.get("file");
            if (fileObj instanceof Map<?, ?> rawFile) {
                Map<String, Object> fileTarget = (Map<String, Object>) rawFile;
                applySignedUrl(fileTarget, parseLong(fileTarget.get("fileId")), "readUrl", "readUrlExpireAt");
            }
        }
    }

    private void applySignedUrl(Map<String, Object> target, Long fileId, String urlKey, String expireAtKey) {
        Optional<ResourceReadUrlExpiryBO> signed = fileId != null
                ? resourceService.signReadUrlWithTtl(fileId, COVER_URL_TTL_SECONDS)
                : Optional.empty();
        if (signed.isPresent()) {
            target.put(urlKey, signed.get().readUrl());
            target.put(expireAtKey, TIME_FORMATTER.format(signed.get().expireAt()));
        } else {
            target.put(urlKey, null);
            target.put(expireAtKey, null);
        }
    }

    private static Long parseLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String str && !str.isBlank()) {
            try {
                return Long.parseLong(str);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private Map<String, Object> parseJsonMap(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return new LinkedHashMap<>(objectMapper.readValue(json, MAP_TYPE));
        } catch (JsonProcessingException exception) {
            throw new OutboxPermanentException("领域事件 payload 解析失败");
        }
    }
}
