package online.longlian.app.pojo.bo.project;

import java.util.List;

public record ProjectMaintainerListResultBO(
        List<ProjectMaintainerItemBO> list,
        int maxCount
) {
}
