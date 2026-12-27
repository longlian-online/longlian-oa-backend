package online.longlian.app.pojo.bo.project;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
public class ProjectMemberResultBO {
    private Long userId;
    private String nickname;
    private String avatarUrl;
    private Boolean isCreator;
    private Boolean isLeader;
    private Boolean isMaintainer;
    private LocalDateTime lastSubmittedAt;
    private Integer completedCount;

    public ProjectMemberResultBO(Long userId, String nickname, String avatarUrl,
                                 Boolean isCreator, Boolean isLeader,
                                 LocalDateTime lastSubmittedAt, Integer completedCount) {
        this(userId, nickname, avatarUrl, isCreator, isLeader, false, lastSubmittedAt, completedCount);
    }
}
