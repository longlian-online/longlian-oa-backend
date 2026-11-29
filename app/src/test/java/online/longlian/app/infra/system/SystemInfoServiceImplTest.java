package online.longlian.app.infra.system;

import org.junit.jupiter.api.Test;
import org.springframework.boot.info.BuildProperties;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class SystemInfoServiceImplTest {

    @Test
    void shouldReturnUtcBuildTime() {
        Properties properties = new Properties();
        properties.setProperty("time", "2026-10-19T02:30:00Z");
        SystemInfoService service = new SystemInfoService(new BuildProperties(properties), "测试 OA");

        assertThat(service.getSystemInfo().getBuildTime()).isEqualTo("2026-10-19T02:30:00Z");
    }

    @Test
    void shouldLeaveMissingBuildTimeUnknown() {
        SystemInfoService service = new SystemInfoService(new BuildProperties(new Properties()), "测试 OA");

        assertThat(service.getSystemInfo().getBuildTime()).isNull();
    }
}
