package online.longlian.app.api.util;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class DatabaseCleanupUtil {

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;
    private volatile List<String> cachedTableNames;
    private volatile String nonEmptyTablesQuery;

    public void initSchema() {
        verifyDatabaseConnection();

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'user'",
                Integer.class
        );
        if (count != null && count > 0) {
            log.info("测试数据库表已存在，跳过建表");
            return;
        }

        Path schemaFile = findSchemaFile();
        log.info("开始执行测试数据库建表脚本: {}", schemaFile);
        try (Connection conn = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(
                    conn,
                    new EncodedResource(new FileSystemResource(schemaFile), StandardCharsets.UTF_8)
            );
            log.info("建表脚本执行完毕");
        } catch (SQLException e) {
            throw new RuntimeException("测试数据库建表失败", e);
        }
    }

    private Path findSchemaFile() {
        Path currentDirectory = Path.of("").toAbsolutePath();
        while (currentDirectory != null) {
            Path schemaFile = currentDirectory.resolve("db/schema.sql");
            if (Files.isRegularFile(schemaFile)) {
                return schemaFile;
            }
            currentDirectory = currentDirectory.getParent();
        }
        throw new IllegalStateException("未找到 db/schema.sql，当前测试工作目录: " + Path.of("").toAbsolutePath());
    }

    private void verifyDatabaseConnection() {
        int maxRetries = 10;
        for (int i = 0; i < maxRetries; i++) {
            try (Connection conn = dataSource.getConnection()) {
                if (conn != null && !conn.isClosed()) {
                    log.info("数据库连接验证成功");
                    return;
                }
            } catch (SQLException e) {
                log.warn("数据库连接验证失败（第{}次尝试）: {} - {}",
                        i + 1, e.getClass().getSimpleName(), e.getMessage());
                if (i < maxRetries - 1) {
                    try {
                        Thread.sleep(2000);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException("数据库连接验证被中断", ie);
                    }
                }
            }
        }
        throw new RuntimeException("数据库连接验证失败，已重试 " + maxRetries + " 次，请检查 MariaDB 和 Redis 服务是否正常运行");
    }

    public void truncateAllTables() {
        List<String> tableNames = getAllTableNames();
        if (tableNames.isEmpty()) {
            log.warn("未检测到任何表，跳过清理");
            return;
        }

        // 外键开关是会话级变量：必须在同一个连接上完成「查非空表 → 关闭外键 → TRUNCATE → 恢复」，
        // 仅对实际含数据的表执行 TRUNCATE，避免每条用例对 40 张空表触发无谓的 InnoDB DDL。
        try (Connection conn = dataSource.getConnection()) {
            List<String> nonEmptyTables = findNonEmptyTables(conn);
            if (nonEmptyTables.isEmpty()) {
                return;
            }
            try (Statement statement = conn.createStatement()) {
                statement.execute("SET FOREIGN_KEY_CHECKS = 0");
                for (String table : nonEmptyTables) {
                    statement.execute("TRUNCATE TABLE `" + table + "`");
                }
            } finally {
                try (Statement restore = conn.createStatement()) {
                    restore.execute("SET FOREIGN_KEY_CHECKS = 1");
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("测试数据清理失败", e);
        }
    }

    private List<String> findNonEmptyTables(Connection conn) throws SQLException {
        List<String> nonEmpty = new ArrayList<>();
        try (Statement statement = conn.createStatement();
             ResultSet rs = statement.executeQuery(nonEmptyTablesQuery)) {
            while (rs.next()) {
                nonEmpty.add(rs.getString(1));
            }
        }
        return nonEmpty;
    }

    private List<String> getAllTableNames() {
        List<String> names = cachedTableNames;
        if (names != null && !names.isEmpty()) {
            return names;
        }
        names = jdbcTemplate.query(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE'",
                (rs, rowNum) -> rs.getString("table_name")
        );
        if (!names.isEmpty()) {
            nonEmptyTablesQuery = names.stream()
                    .map(t -> "SELECT '" + t + "' AS tbl FROM DUAL WHERE EXISTS (SELECT 1 FROM `" + t + "`)")
                    .collect(Collectors.joining(" UNION ALL "));
            cachedTableNames = names;
        }
        return names;
    }
}
