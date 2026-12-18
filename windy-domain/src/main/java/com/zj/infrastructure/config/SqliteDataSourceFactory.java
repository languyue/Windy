package com.zj.infrastructure.config;

import com.zaxxer.hikari.HikariDataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * SQLite 文件库的数据源与首次初始化。
 *
 * <p>SQLite 模式只服务于单机部署：console 与 master 各持一个连接池，指向同一个库文件，
 * 依靠 WAL + busy_timeout 串行化写入，不做任何跨主机的假设。</p>
 *
 * <p>初始化是幂等的：建表脚本全部 IF NOT EXISTS，种子数据全部 INSERT OR IGNORE，
 * 因此两个进程同时首启、或反复重启都不会写坏数据。</p>
 *
 * @author guyuelan
 */
@Slf4j
public final class SqliteDataSourceFactory {

    /**
     * 建表脚本版本，写入 PRAGMA user_version。
     *
     * <p>SQLite 无法原地修改列定义（ALTER COLUMN、加主键都要重建表），
     * 因此只支持 ADD COLUMN 这类向前兼容的增量迁移；更高版本或需要重建表的变更
     * 仍然拒绝启动并提示备份后删库重建。建表与建索引都带 IF NOT EXISTS，
     * 版本一致时每次启动只补建缺失对象。</p>
     */
    private static final int SCHEMA_VERSION = 14;

    /**
     * 写锁等待时间，覆盖另一个进程正在写库的窗口
     */
    private static final int BUSY_TIMEOUT_MILLIS = 10_000;

    /**
     * WAL 下读可以并发，写始终串行，小池足够
     */
    private static final int MAX_POOL_SIZE = 4;

    private static final String SCHEMA_SCRIPT = "db/sqlite/windy-sqlite-schema.sql";

    private static final String DATA_SCRIPT = "db/sqlite/windy-sqlite-data.sql";

    private SqliteDataSourceFactory() {
    }

    public static HikariDataSource create(Path databaseFile, boolean initialize) {
        Path absoluteFile = databaseFile.toAbsolutePath().normalize();
        createParentDirectory(absoluteFile);
        SQLiteDataSource sqliteDataSource = new SQLiteDataSource(sqliteConfig());
        sqliteDataSource.setUrl("jdbc:sqlite:" + absoluteFile);
        if (initialize) {
            initializeDatabase(sqliteDataSource, absoluteFile);
        } else {
            log.info("skip sqlite initialization, file={}", absoluteFile);
        }
        return hikariDataSource(sqliteDataSource);
    }

    private static SQLiteConfig sqliteConfig() {
        SQLiteConfig config = new SQLiteConfig();
        // 另一个进程正在写时先等待而不是直接抛 SQLITE_BUSY
        config.setBusyTimeout(BUSY_TIMEOUT_MILLIS);
        // 跨进程并发读 + 单写，是 console 与 master 共享文件的必要前提
        config.setJournalMode(SQLiteConfig.JournalMode.WAL);
        // WAL 下 NORMAL 不会损坏库，只会丢失进程崩溃前的最后一笔提交
        config.setSynchronous(SQLiteConfig.SynchronousMode.NORMAL);
        config.enforceForeignKeys(true);
        return config;
    }

    private static HikariDataSource hikariDataSource(SQLiteDataSource sqliteDataSource) {
        HikariDataSource hikariDataSource = new HikariDataSource();
        hikariDataSource.setPoolName("windy-sqlite");
        hikariDataSource.setDataSource(sqliteDataSource);
        hikariDataSource.setMaximumPoolSize(MAX_POOL_SIZE);
        hikariDataSource.setMinimumIdle(1);
        hikariDataSource.setConnectionTimeout(BUSY_TIMEOUT_MILLIS);
        return hikariDataSource;
    }

    private static void initializeDatabase(SQLiteDataSource dataSource, Path databaseFile) {
        try (Connection connection = dataSource.getConnection()) {
            int schemaVersion = readSchemaVersion(connection);
            if (schemaVersion > SCHEMA_VERSION) {
                throw new IllegalStateException(String.format(
                    "本地 SQLite 库版本 %d 高于当前支持的 %d，请使用新版本程序或备份后重建: %s",
                    schemaVersion, SCHEMA_VERSION, databaseFile));
            }
            if (schemaVersion > 0 && schemaVersion < SCHEMA_VERSION) {
                migrateSchema(connection, schemaVersion);
            }
            log.info("initialize sqlite schema, file={}, schemaVersion={}", databaseFile, schemaVersion);
            ScriptUtils.executeSqlScript(connection, new ClassPathResource(SCHEMA_SCRIPT));
            execute(connection, "PRAGMA user_version = " + SCHEMA_VERSION);
            if (isEmpty(connection, "user")) {
                log.info("import sqlite seed data, file={}", databaseFile);
                ScriptUtils.executeSqlScript(connection, new ClassPathResource(DATA_SCRIPT));
            }
            log.info("sqlite database ready, file={}, tables={}",
                databaseFile, countUserTables(connection));
        } catch (SQLException e) {
            throw new IllegalStateException("初始化 SQLite 数据库失败: " + databaseFile, e);
        }
    }

    /**
     * 按版本顺序执行向前兼容的增量迁移。
     */
    private static void migrateSchema(Connection connection, int fromVersion) throws SQLException {
        if (fromVersion < 6) {
            addColumnIfMissing(connection, "api_token", "scope_operate", "TEXT DEFAULT NULL");
        }
        if (fromVersion < 7) {
            addColumnIfMissing(connection, "demand", "parent_id", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "bug", "parent_id", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "bug", "expect_time", "INTEGER DEFAULT NULL");
        }
        if (fromVersion < 8) {
            addColumnIfMissing(connection, "service_api", "status", "INTEGER NOT NULL DEFAULT 1");
        }
        if (fromVersion < 9) {
            addColumnIfMissing(connection, "pipeline", "template_id", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline", "template_name", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_history", "commit_id", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_history", "commit_user", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_history", "commit_message", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_history", "current_stage_id", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_history", "start_time", "INTEGER DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_history", "end_time", "INTEGER DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_history", "duration", "INTEGER DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_history", "trigger_type", "INTEGER DEFAULT NULL");
        }
        if (fromVersion < 10) {
            migrateBusinessStatus(connection);
        }
        if (fromVersion < 11) {
            addColumnIfMissing(connection, "pipeline_history", "artifact_id", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_history", "artifact_version", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_history", "artifact_type", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_history", "artifact_digest", "TEXT DEFAULT NULL");
        }
        if (fromVersion < 12) {
            addColumnIfMissing(connection, "pipeline", "scope", "TEXT NOT NULL DEFAULT 'service'");
            addColumnIfMissing(connection, "pipeline", "stage", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_history", "service_id", "TEXT DEFAULT NULL");
            execute(connection, "UPDATE `pipeline_template` SET `stage` = 'dev' WHERE `stage` = 'common'");
        }
        if (fromVersion < 13) {
            addColumnIfMissing(connection, "pipeline_history", "scope", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_history", "stage", "TEXT DEFAULT NULL");
            // 存量历史按所属流水线补齐归属与阶段，避免列表筛选与展示缺字段
            execute(connection, "UPDATE `pipeline_history` SET `scope` = (SELECT `scope` FROM `pipeline` "
                + "WHERE `pipeline`.`pipeline_id` = `pipeline_history`.`pipeline_id`) WHERE `scope` IS NULL");
            execute(connection, "UPDATE `pipeline_history` SET `stage` = (SELECT `stage` FROM `pipeline` "
                + "WHERE `pipeline`.`pipeline_id` = `pipeline_history`.`pipeline_id`) WHERE `stage` IS NULL");
        }
        if (fromVersion < 14) {
            dropFeatureInfoTestStep(connection);
        }
    }

    /**
     * feature_info 不再保存测试步骤；SQLite 3.34 不支持 DROP COLUMN，
     * 仅对仍带该列的存量库重建表并保留原有数据。
     */
    private static void dropFeatureInfoTestStep(Connection connection) throws SQLException {
        if (!hasColumn(connection, "feature_info", "test_step")) {
            return;
        }
        boolean autoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            execute(connection, "CREATE TABLE `feature_info_new` ("
                + "`id` INTEGER NOT NULL,"
                + "`test_case_id` TEXT NOT NULL DEFAULT '',"
                + "`feature_id` TEXT NOT NULL DEFAULT '',"
                + "`feature_name` TEXT DEFAULT NULL,"
                + "`parent_id` TEXT DEFAULT NULL,"
                + "`feature_type` INTEGER NOT NULL DEFAULT '1',"
                + "`status` INTEGER NOT NULL DEFAULT '1',"
                + "`create_time` INTEGER NOT NULL,"
                + "`update_time` INTEGER DEFAULT NULL,"
                + "`sort_order` INTEGER DEFAULT '1',"
                + "`description` TEXT DEFAULT NULL,"
                + "PRIMARY KEY (id))");
            execute(connection, "INSERT INTO `feature_info_new` (`id`, `test_case_id`, `feature_id`, "
                + "`feature_name`, `parent_id`, `feature_type`, `status`, `create_time`, `update_time`, "
                + "`sort_order`, `description`) SELECT `id`, `test_case_id`, `feature_id`, `feature_name`, "
                + "`parent_id`, `feature_type`, `status`, `create_time`, `update_time`, `sort_order`, "
                + "`description` FROM `feature_info`");
            execute(connection, "DROP TABLE `feature_info`");
            execute(connection, "ALTER TABLE `feature_info_new` RENAME TO `feature_info`");
            execute(connection, "CREATE UNIQUE INDEX IF NOT EXISTS `feature_info_uk_feature_id` "
                + "ON `feature_info` (feature_id)");
            execute(connection, "CREATE INDEX IF NOT EXISTS `feature_info_idx_test_case_id` "
                + "ON `feature_info` (test_case_id)");
            connection.commit();
            log.info("migrate sqlite schema: drop column feature_info.test_step");
        } catch (SQLException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(autoCommit);
        }
    }

    /**
     * 状态流调整的历史数据兼容：需求已发布不再是终态并新增验收相关状态；
     * 迭代已关闭调整语义为已取消。
     */
    private static void migrateBusinessStatus(Connection connection) throws SQLException {
        execute(connection, "UPDATE `business_status` SET `operate_type` = 1 WHERE `type` = 'DEMAND' AND `status_value` = 5");
        execute(connection, "UPDATE `business_status` SET `sort` = 8 WHERE `type` = 'DEMAND' AND `status_value` = 6");
        execute(connection, "INSERT OR IGNORE INTO `business_status` (`id`, `status_name`, `type`, `sort`, `status_value`, `status_color`, `operate_type`) VALUES (33, '验收未通过', 'DEMAND', 6, 7, '#E6A23C', 1)");
        execute(connection, "INSERT OR IGNORE INTO `business_status` (`id`, `status_name`, `type`, `sort`, `status_value`, `status_color`, `operate_type`) VALUES (34, '已验收', 'DEMAND', 7, 8, '#67C23A', 2)");
        execute(connection, "UPDATE `business_status` SET `status_name` = '已取消', `sort` = 4 WHERE `type` = 'ITERATION' AND `status_value` = 3");
        execute(connection, "UPDATE `business_status` SET `sort` = 3 WHERE `type` = 'ITERATION' AND `status_value` = 4");
    }

    private static void addColumnIfMissing(Connection connection, String table, String column,
        String definition) throws SQLException {
        if (hasColumn(connection, table, column)) {
            return;
        }
        execute(connection, String.format("ALTER TABLE `%s` ADD COLUMN `%s` %s", table, column, definition));
        log.info("migrate sqlite schema: add column {}.{}", table, column);
    }

    private static boolean hasColumn(Connection connection, String table, String column)
        throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("PRAGMA table_info(`" + table + "`)")) {
            while (resultSet.next()) {
                if (column.equalsIgnoreCase(resultSet.getString("name"))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void createParentDirectory(Path databaseFile) {
        Path parent = databaseFile.getParent();
        if (parent == null) {
            return;
        }
        try {
            Files.createDirectories(parent);
        } catch (IOException e) {
            throw new IllegalStateException("创建 SQLite 数据目录失败: " + parent, e);
        }
    }

    private static int readSchemaVersion(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("PRAGMA user_version")) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }

    private static int countUserTables(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                 "SELECT count(*) FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'")) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }

    private static boolean isEmpty(Connection connection, String table) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("SELECT count(*) FROM `" + table + "`")) {
            resultSet.next();
            return resultSet.getInt(1) == 0;
        }
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
