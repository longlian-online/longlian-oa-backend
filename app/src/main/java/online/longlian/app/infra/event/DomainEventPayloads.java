package online.longlian.app.infra.event;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 领域事件标准嵌套对象构造工具，确保关联实体自描述与 ID 字符串化。
 */
public final class DomainEventPayloads {

    private DomainEventPayloads() {
    }

    public static Map<String, Object> projectRef(Long projectId, String title, Long coverFileId) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", Long.toString(projectId));
        map.put("title", title);
        if (coverFileId != null) {
            map.put("coverFileId", Long.toString(coverFileId));
        }
        return map;
    }

    public static Map<String, Object> itemRef(Long itemId, String title) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", Long.toString(itemId));
        map.put("title", title);
        return map;
    }

    public static Map<String, Object> idNameRef(Long id, String name) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", Long.toString(id));
        map.put("name", name);
        return map;
    }

    public static Map<String, Object> userRef(Long userId, String nickname) {
        if (userId == null) {
            return null;
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("userId", Long.toString(userId));
        map.put("nickname", normalizeNickname(nickname));
        return map;
    }

    public static String normalizeNickname(String nickname) {
        return (nickname == null || nickname.isBlank()) ? null : nickname;
    }
}
