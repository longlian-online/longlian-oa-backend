package online.longlian.app.infra.system;

import java.time.Instant;
import online.longlian.app.pojo.bo.common.SystemInfoResultBO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.info.BuildProperties;
import org.springframework.stereotype.Service;

@Service
public class SystemInfoService {

    private final BuildProperties buildProperties;
    private final String displayName;

    public SystemInfoService(BuildProperties buildProperties,
                                 @Value("${longlian.display-name}") String displayName) {
        this.buildProperties = buildProperties;
        this.displayName = displayName;
    }

    public SystemInfoResultBO getSystemInfo() {
        Instant buildTime = buildProperties.getTime();
        return new SystemInfoResultBO(buildProperties.getVersion(), buildTime == null ? null : buildTime.toString(), displayName);
    }
}
