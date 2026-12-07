package online.longlian.app.common.properties;

import lombok.Data;
import online.longlian.common.enumeration.StorageType;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

import java.time.Duration;

@ConfigurationProperties(prefix = "storage")
@Data
public class StorageProperties {
    private StorageType type;
    private long presignedUrlTtlSeconds = 300;
    private Duration unboundResourceRetention = Duration.ofHours(24);
    private Duration abandonedResourceRetention = Duration.ofDays(30);
    private Duration sizeReconcileInterval = Duration.ofHours(24);
    private CdnConfig cdn;
    private LocalConfig local;
    private CosConfig cos;
    private MultipartConfig multipart = new MultipartConfig();

    @Data
    public static class MultipartConfig {
        private long thresholdBytes = 10L * 1024 * 1024;
        private long partSizeBytes = 5L * 1024 * 1024;
        private Duration sessionTtl = Duration.ofHours(2);
        private Duration partUrlTtl = Duration.ofHours(2);
        private int maxBatchParts = 20;
    }

    @Data
    public static class CdnConfig {
        private boolean enabled;
        private String urlPrefix;
        private String authKey;
        /** Must match the Type D validity period configured in EdgeOne. */
        private long authTtlSeconds = 300;
        /** Portion of the authentication lifetime during which a URL is reused. */
        private int urlReusePercent = 80;
    }

    @Data
    public static class LocalConfig {
        private String directory;
    }

    @Data
    public static class CosConfig {
        private String bucket;
        private String secretId;
        private String region;
        private String secretKey;

        public boolean isConfigured() {
            return StringUtils.hasText(bucket)
                    && StringUtils.hasText(region)
                    && StringUtils.hasText(secretId)
                    && StringUtils.hasText(secretKey);
        }
    }
}
