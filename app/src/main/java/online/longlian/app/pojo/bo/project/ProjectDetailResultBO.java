package online.longlian.app.pojo.bo.project;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.ProjectStatus;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectDetailResultBO {
    private Long id;
    private String title;
    private String alias;
    private String coverUrl;
    private String thumbnailUrl;
    private Long typeId;
    private String typeName;
    private String metadata;
    private String description;
    private ProjectStatus status;
    private Integer progressPercent;
    private Integer claimedTaskCount;
    private Integer pendingTaskCount;
    private Boolean inWorkshop;
    private Long creatorId;
    private String creatorNickname;
    private Long leaderId;
    private String leaderNickname;
    private Boolean isCreator;
    private Boolean isLeader;
    private Boolean isMaintainer;
    private Boolean canManage;
    private Boolean canAdminister;
    private Boolean hasItems;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
