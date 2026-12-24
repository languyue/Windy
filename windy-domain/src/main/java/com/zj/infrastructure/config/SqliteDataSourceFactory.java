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
    private static final int SCHEMA_VERSION = 26;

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
        if (fromVersion < 15) {
            addColumnIfMissing(connection, "pipeline_artifact", "change_id", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_artifact", "change_name", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_artifact", "relation_type", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_artifact", "relation_id", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_artifact", "relation_name", "TEXT DEFAULT NULL");
        }
        if (fromVersion < 16) {
            seedArtifactUploadAction(connection);
        }
        if (fromVersion < 17) {
            addColumnIfMissing(connection, "user", "password_update_time", "INTEGER DEFAULT NULL");
        }
        if (fromVersion < 18) {
            seedAuditMenuResource(connection);
        }
        if (fromVersion < 19) {
            addColumnIfMissing(connection, "user", "last_login_time", "INTEGER DEFAULT NULL");
            addColumnIfMissing(connection, "user", "last_login_ip", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "user", "lock_until", "INTEGER DEFAULT NULL");
            addColumnIfMissing(connection, "user", "password_expire_time", "INTEGER DEFAULT NULL");
            addColumnIfMissing(connection, "user", "mfa_enabled", "INTEGER NOT NULL DEFAULT 0");
            addColumnIfMissing(connection, "user", "mfa_secret", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "user", "mfa_last_used_step", "INTEGER DEFAULT NULL");
        }
        if (fromVersion < 20) {
            addColumnIfMissing(connection, "password_reset_request", "handle_by_name",
                "TEXT DEFAULT NULL");
            backfillResetRequestHandleByName(connection);
        }
        if (fromVersion < 21) {
            dropLegacyEnvironmentTable(connection);
        }
        if (fromVersion < 22) {
            addColumnIfMissing(connection, "pipeline_history", "stage_snapshot", "TEXT DEFAULT NULL");
        }
        if (fromVersion < 23) {
            addColumnIfMissing(connection, "service_generate", "description", "TEXT DEFAULT NULL");
        }
        if (fromVersion < 24) {
            addColumnIfMissing(connection, "pipeline_node", "parallel", "INTEGER NOT NULL DEFAULT 0");
            addColumnIfMissing(connection, "pipeline_history", "pr_id", "TEXT DEFAULT NULL");
            seedPrNodes(connection);
        }
        if (fromVersion < 25) {
            addColumnIfMissing(connection, "pipeline_action", "method", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_action", "script", "TEXT DEFAULT NULL");
        }
        if (fromVersion < 26) {
            addColumnIfMissing(connection, "pipeline_action", "definition", "TEXT DEFAULT NULL");
            addColumnIfMissing(connection, "pipeline_action", "definition_version",
                "INTEGER NOT NULL DEFAULT 1");
        }
    }

    /**
     * 环境管理模型重构：旧 environment 表结构与新模型不兼容，物理删除后由建表脚本按新结构重建；
     * 环境成员/变量/应用/部署记录/续期日志/端口等新表由建表脚本的 IF NOT EXISTS 自动补齐。
     */
    private static void dropLegacyEnvironmentTable(Connection connection) throws SQLException {
        if (!hasTable(connection, "environment")) {
            return;
        }
        execute(connection, "DROP TABLE `environment`");
        log.info("migrate sqlite schema: drop legacy environment table");
    }

    /**
     * 存量找回申请按处理人 ID 回填处理人昵称，避免历史记录处理人一栏为空。
     */
    private static void backfillResetRequestHandleByName(Connection connection) throws SQLException {
        if (!hasTable(connection, "password_reset_request") || !hasTable(connection, "user")) {
            return;
        }
        execute(connection, "UPDATE `password_reset_request` SET `handle_by_name` = ("
            + "SELECT COALESCE(NULLIF(`user`.`nick_name`, ''), `user`.`user_name`) "
            + "FROM `user` WHERE `user`.`user_id` = `password_reset_request`.`handle_by`) "
            + "WHERE `handle_by_name` IS NULL AND `handle_by` IS NOT NULL "
            + "AND EXISTS (SELECT 1 FROM `user` "
            + "WHERE `user`.`user_id` = `password_reset_request`.`handle_by`)");
        log.info("migrate sqlite schema: backfill password_reset_request.handle_by_name");
    }

    /**
     * 存量库补种「系统审计」菜单与权限点授权：SQLite 种子脚本只在 user 表为空时导入，
     * 已有库需要通过版本迁移补齐；菜单资源授予系统管理菜单角色，审计查看权限点
     * 资源由 PermissionPointResourceSyncer 启动时创建并同步，这里预先建立角色绑定。
     */
    private static void seedAuditMenuResource(Connection connection) throws SQLException {
        if (!hasTable(connection, "resource")) {
            return;
        }
        execute(connection, "INSERT OR IGNORE INTO `resource` (`resource_id`, `resource_name`, "
            + "`parent_id`, `sort_order`, `content`, `visible`, `icon`, `create_time`, `update_time`, "
            + "`operate`, `resource_type`) VALUES "
            + "('9b8f6be42458c130ce6ecc6691305a3e', '系统审计-菜单', NULL, NULL, 'm10021', 0, NULL, "
            + "1766112000000, 1766112000000, 'GET', 2), "
            + "('perm:df76e87fe9ac561770cf9d3146cb6034', '系统审计-查看', NULL, 12, 'audit:read', 1, "
            + "NULL, 1766112000000, 1766112000000, '*', 1)");
        if (hasTable(connection, "role_resource")) {
            execute(connection, "INSERT OR IGNORE INTO `role_resource` (`resource_id`, `role_id`) VALUES "
                + "('9b8f6be42458c130ce6ecc6691305a3e', 'fa16a5f788784e25a280fb6adadfc831'), "
                + "('perm:df76e87fe9ac561770cf9d3146cb6034', 'fa16a5f788784e25a280fb6adadfc831')");
        }
        log.info("migrate sqlite schema: seed audit menu resource");
    }

    /**
     * 存量库补种「PR审核」与「合并PR」节点类型及执行器，保证 PR 发布模版在升级后可用。
     */
    private static void seedPrNodes(Connection connection) throws SQLException {
        if (hasTable(connection, "node_bind")) {
            execute(connection, "INSERT OR IGNORE INTO `node_bind` (`id`, `node_id`, `node_name`, "
                + "`user_id`, `description`, `create_time`, `update_time`) VALUES "
                + "(8, 'a1b2c3d4e5f64789a0b1c2d3e4f5a601', 'PR审核', 'admin', '同步Git平台PR的审核(CR)状态并推进节点', "
                + "1766400000000, 1766400000000), "
                + "(9, 'a1b2c3d4e5f64789a0b1c2d3e4f5a602', '合并PR', 'admin', '在Git平台自动合并PR并按需创建tag与删除源分支', "
                + "1766400000000, 1766400000000)");
        }
        if (hasTable(connection, "pipeline_action")) {
            execute(connection, "INSERT OR IGNORE INTO `pipeline_action` (`id`, `action_id`, `action_name`, "
                + "`node_id`, `action_url`, `param_detail`, `query_url`, `result`, `description`, `execute_type`, "
                + "`create_time`, `update_time`, `headers`, `query_expression`, `body_type`) VALUES "
                + "(8, 'a1b2c3d4e5f64789a0b1c2d3e4f5b601', 'PR审核', 'a1b2c3d4e5f64789a0b1c2d3e4f5a601', NULL, "
                + "'[]', NULL, '[]', '同步Git平台PR的CR审核状态，CR达标后节点自动通过，PR被关闭或合并后节点自动结束', "
                + "'PR_REVIEW', 1766400000000, 1766400000000, NULL, NULL, NULL), "
                + "(9, 'a1b2c3d4e5f64789a0b1c2d3e4f5b602', '合并PR', 'a1b2c3d4e5f64789a0b1c2d3e4f5a602', NULL, "
                + "'[]', NULL, '[]', '审核通过且前序节点完成后自动在Git平台合并PR，支持合并后创建tag与删除源分支', "
                + "'PR_MERGE', 1766400000000, 1766400000000, NULL, NULL, NULL)");
        }
        log.info("migrate sqlite schema: seed pr nodes");
    }

    /**
     * 存量库补种节点类型与「制品上传」执行器：SQLite 种子脚本只在 user 表为空时导入，
     * 已有库需要通过版本迁移补齐；INSERT OR IGNORE 保证重复执行安全。
     */
    private static void seedArtifactUploadAction(Connection connection) throws SQLException {
        if (hasTable(connection, "node_bind")) {
            execute(connection, "INSERT OR IGNORE INTO `node_bind` (`id`, `node_id`, `node_name`, "
                + "`user_id`, `description`, `create_time`, `update_time`) VALUES "
                + "(1, '07db7de5f7df4b7fa570ef9b14af24e9', '代码构建', 'admin', '代码构建', 1692540580625, 1692540580625), "
                + "(2, 'a13bf21127284a348ae151e78bbecc0c', '执行等待', 'admin', '执行等待', 1692540629263, 1692540629263), "
                + "(3, '3dcd3dc023234abc8892001426d1d3ec', '部署', 'admin', '代码部署', 1692540643877, 1692540643877), "
                + "(4, 'ce78243933964da78c09c9122c043053', '用例任务', 'admin', '用例任务测试', 1692540667088, 1692540667088), "
                + "(5, '5851a43339974fa6b9100c7509502a21', '人工卡点', 'admin', '人工卡点', 1692540686733, 1692540686733), "
                + "(6, '3884dbd25e974a508554bf575648fa92', '合并代码', 'admin', '合并代码', 1692540711592, 1692540711592), "
                + "(7, '7b1c9e4d2f8a4c6e9b3d5a7f1e2c4d68', '制品上传', 'admin', '将构建产物上传为制品', 1766112000000, 1766112000000)");
        }
        if (hasTable(connection, "pipeline_action")) {
            execute(connection, "INSERT OR IGNORE INTO `pipeline_action` (`id`, `action_id`, `action_name`, "
                + "`node_id`, `action_url`, `param_detail`, `query_url`, `result`, `description`, `execute_type`, "
                + "`create_time`, `update_time`, `headers`, `query_expression`, `body_type`) VALUES "
                + "(7, '5f8e2a1c9d3b4e6f8a1c3e5d7b9f2a4c', '制品上传', '7b1c9e4d2f8a4c6e9b3d5a7f1e2c4d68', NULL, "
                + "'[]', NULL, '[]', '将构建节点产生的构建产物直接上传为制品，需位于构建节点之后', 'ARTIFACT', "
                + "1766112000000, 1766112000000, NULL, NULL, NULL)");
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
        if (!hasTable(connection, table) || hasColumn(connection, table, column)) {
            return;
        }
        execute(connection, String.format("ALTER TABLE `%s` ADD COLUMN `%s` %s", table, column, definition));
        log.info("migrate sqlite schema: add column {}.{}", table, column);
    }

    private static boolean hasTable(Connection connection, String table) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                 "SELECT count(*) FROM sqlite_master WHERE type='table' AND name='" + table + "'")) {
            resultSet.next();
            return resultSet.getInt(1) > 0;
        }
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
