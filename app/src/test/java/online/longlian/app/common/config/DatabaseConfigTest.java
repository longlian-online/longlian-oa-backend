package online.longlian.app.common.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.mariadb.jdbc.Configuration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.jdbc.DatabaseDriver;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class DatabaseConfigTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class));

    /** 已提交的运行模板必须使用 MariaDB JDBC URL 且不再保留废弃的多数据源切换项。 */
    @Test
    void shouldUseMariaDbInApplicationConfigurations() throws IOException, SQLException {
        for (String resource : new String[]{"application.yml.example", "application-test.yml"}) {
            assertMariaDbConfiguration(resource, new ClassPathResource(resource));
        }
        for (String relativePath : new String[]{
                "devops/application-prod.yml.example",
                "devops/k8s/overlays/prod/application-prod.yml.example"
        }) {
            assertMariaDbConfiguration(relativePath, new FileSystemResource(findRepoFile(relativePath)));
        }
    }

    /** Spring Boot 必须通过 spring.datasource.* 自动配置默认 HikariCP 并识别 MariaDB 驱动。 */
    @Test
    void shouldAutoConfigureHikariDataSourceForMariaDb() {
        contextRunner
                .withPropertyValues(
                        "spring.datasource.url=jdbc:mariadb://localhost:3306/longlian_oa?sslMode=disable&timezone=+08:00",
                        "spring.datasource.username=longlian",
                        "spring.datasource.password=secret",
                        "spring.datasource.hikari.maximum-pool-size=16",
                        "spring.datasource.hikari.pool-name=longlian-oa-pool"
                )
                .run(context -> {
                    assertThat(context).hasSingleBean(DataSource.class);
                    DataSource dataSource = context.getBean(DataSource.class);
                    assertThat(dataSource).isInstanceOf(HikariDataSource.class);

                    HikariDataSource hikariDataSource = (HikariDataSource) dataSource;
                    assertThat(hikariDataSource.getDriverClassName()).isEqualTo("org.mariadb.jdbc.Driver");
                    assertThat(hikariDataSource.getJdbcUrl())
                            .isEqualTo("jdbc:mariadb://localhost:3306/longlian_oa?sslMode=disable&timezone=+08:00");
                    assertThat(hikariDataSource.getUsername()).isEqualTo("longlian");
                    assertThat(hikariDataSource.getPassword()).isEqualTo("secret");
                    assertThat(hikariDataSource.getMaximumPoolSize()).isEqualTo(16);
                    assertThat(hikariDataSource.getPoolName()).isEqualTo("longlian-oa-pool");
                });
    }

    /** 测试环境会缓存多个 Spring 上下文，必须限制单池空闲连接数，避免耗尽 MariaDB 默认 max_connections。 */
    @Test
    void shouldBoundHikariPoolInTestProfile() throws IOException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader()
                .load("application-test.yml", new ClassPathResource("application-test.yml"));

        assertThat(sources).isNotEmpty();
        PropertySource<?> source = sources.getFirst();
        Object minimumIdle = source.getProperty("spring.datasource.hikari.minimum-idle");
        Object maximumPoolSize = source.getProperty("spring.datasource.hikari.maximum-pool-size");
        Object idleTimeout = source.getProperty("spring.datasource.hikari.idle-timeout");

        assertThat(minimumIdle).isInstanceOf(Number.class);
        assertThat(maximumPoolSize).isInstanceOf(Number.class);
        assertThat(idleTimeout).isInstanceOf(Number.class);

        int minIdle = ((Number) minimumIdle).intValue();
        int maxPool = ((Number) maximumPoolSize).intValue();
        long idleTimeoutMs = ((Number) idleTimeout).longValue();
        assertThat(minIdle).isBetween(0, 2);
        assertThat(maxPool).isGreaterThan(minIdle).isLessThanOrEqualTo(8);
        assertThat(idleTimeoutMs).isGreaterThanOrEqualTo(10_000L);
    }

    /** 分页插件必须固定使用 MariaDB 方言，不再保留运行时切换分支。 */
    @Test
    void shouldUseMariaDbPaginationDialect() {
        MybatisPlusInterceptor interceptor = new MybatisPlusConfig().mybatisPlusInterceptor();

        assertThat(interceptor.getInterceptors()).singleElement()
                .isInstanceOfSatisfying(PaginationInnerInterceptor.class,
                        pagination -> assertThat(pagination.getDbType()).isEqualTo(DbType.MARIADB));
    }

    private static void assertMariaDbConfiguration(String name, Resource resource) throws IOException, SQLException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader().load(name, resource);

        assertThat(sources).isNotEmpty();
        PropertySource<?> source = sources.getFirst();
        assertThat(source.getProperty("longlian.datasource.type")).isNull();
        assertThat(source.getProperty("sqlite.datasource.url")).isNull();

        Object urlProperty = source.getProperty("spring.datasource.url");
        assertThat(urlProperty).isNotNull();
        String jdbcUrl = urlProperty.toString();
        assertThat(jdbcUrl)
                .startsWith("jdbc:mariadb://")
                .contains("timezone=+08:00")
                .doesNotContain("timezone=%2B08:00");
        assertThat(DatabaseDriver.fromJdbcUrl(jdbcUrl)).isEqualTo(DatabaseDriver.MARIADB);

        String timezone = Configuration.parse(jdbcUrl).timezone();
        assertThat(timezone).isEqualTo("+08:00");
        assertThatCode(() -> ZoneId.of(timezone)).doesNotThrowAnyException();
    }

    private static Path findRepoFile(String relativePath) {
        Path currentDirectory = Path.of("").toAbsolutePath();
        while (currentDirectory != null) {
            Path candidate = currentDirectory.resolve(relativePath);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
            currentDirectory = currentDirectory.getParent();
        }
        throw new IllegalStateException("未找到配置文件: " + relativePath);
    }
}
