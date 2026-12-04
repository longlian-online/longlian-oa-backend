package online.longlian.app.pojo.bo.project;

import lombok.Data;
import online.longlian.app.pojo.entity.Project;

@Data
public class ProjectSearchResultBO {
    private Long projectId;
    private Project project;
    private String matchedMetadataPaths;
}
