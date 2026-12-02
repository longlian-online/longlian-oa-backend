package online.longlian.app.pojo.bo.project;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectAccessResultBO {
    private Long creatorId;
    private Long leaderId;

    public ProjectAccessResultBO(Long leaderId) {
        this.creatorId = leaderId;
        this.leaderId = leaderId;
    }

    public Long effectiveLeaderId() {
        return leaderId != null ? leaderId : creatorId;
    }
}
