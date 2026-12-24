package online.longlian.app.pojo.bo.project;

import java.time.LocalDateTime;

public record ProjectLookupResultBO(Long projectId, String projectTitle, Long typeId, String typeName,
                                    LocalDateTime sortTime) {
}
