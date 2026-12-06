package online.longlian.app.pojo.bo.project.workshop.blocker;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class TaskInstanceLatestRejectionBO {

    private Long taskInstanceId;
    private LocalDateTime latestRejectedAt;
}
