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
    private static final int SCHEMA_VERSION = 29;

    /**
     * 写锁等待时间，覆盖另一个进程正在写库的窗口
     */
    private static final int BUSY_TIMEOUT_MILLIS = 10_000;

    /**
     * WAL 下读可以并发，写始终串行，小池足够
     */
    private static final int MAX_POOL_SIZE = 4;

    private static final String SCHEMA_SCRIPT = "sql/sqlite/windy-sqlite-schema.sql";

    private static final String DATA_SCRIPT = "sql/sqlite/windy-sqlite-data.sql";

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
            boolean seedImported = isEmpty(connection, "user");
            if (seedImported) {
                log.info("import sqlite seed data, file={}", databaseFile);
                ScriptUtils.executeSqlScript(connection, new ClassPathResource(DATA_SCRIPT));
            }
            if (schemaVersion > 0 && schemaVersion < 27) {
                upgradeDemoSeedData(connection, databaseFile, seedImported);
            }
            execute(connection, "PRAGMA user_version = " + SCHEMA_VERSION);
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
        if (fromVersion < 28) {
            seedEnvPermissionBindings(connection);
        }
        if (fromVersion < 29) {
            rebuildBuiltinRoles(connection);
        }
    }

    /**
     * 存量库补种默认演示数据（v27）：SQLite 种子脚本只在 user 表为空时导入，已有库需要把
     * windy.sql 新增的服务、API、测试集、任务、需求、环境、流水线模版等默认数据补齐，
     * 并修正历史种子里的脏数据。建表脚本先于本方法执行，保证补种用到的表都已存在。
     */
    private static void upgradeDemoSeedData(Connection connection, Path databaseFile,
        boolean seedImported) throws SQLException {
        if (!seedImported) {
            log.info("upgrade sqlite default seed data, file={}", databaseFile);
            ScriptUtils.executeSqlScript(connection, new ClassPathResource(DATA_SCRIPT));
        }
        // node_bind 历史种子指向不存在的 admin 账号，统一归属默认管理员 windy
        execute(connection, "UPDATE `node_bind` SET `user_id` = 'd595a3d55b4e47978dd25cb8acb3e753' "
            + "WHERE `user_id` = 'admin'");
        // 清理历史种子里的悬空角色绑定与悬空服务成员
        execute(connection, "DELETE FROM `user_role` "
            + "WHERE `user_id` = '8484171e0805487ca4afdb990c2a74d8'");
        execute(connection, "DELETE FROM `resource_member` "
            + "WHERE `resource_id` = 'c803c94b2f8f45e8a09b56168d2d14b0' AND `member_type` = 'service'");
        // 演示流水线补齐阶段，满足模版阶段校验（dev/pr/staging/prod）
        execute(connection, "UPDATE `pipeline` SET `stage` = 'dev' WHERE `pipeline_id` IN "
            + "('e9750851db224383b49a0952d8bf1245', '4dd645438ba6496590be022af87e662b') "
            + "AND `stage` IS NULL");
        log.info("sqlite default seed data upgraded");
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
     * 已有库需要通过版本迁移补齐；菜单资源授予审计员角色，审计查看权限点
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
                + "('9b8f6be42458c130ce6ecc6691305a3e', '3b763e7bc26893f38b9c823ff07d3703'), "
                + "('perm:df76e87fe9ac561770cf9d3146cb6034', '3b763e7bc26893f38b9c823ff07d3703')");
        }
        log.info("migrate sqlite schema: seed audit menu resource");
    }

    /**
     * 环境接口纳入权限点管控（v28）：为内置岗位角色补齐环境查看/管理权限点绑定。
     * 权限点资源由 PermissionPointResourceSyncer 启动时创建并同步，这里只建立角色绑定；
     * 角色 ID 与 v29 重构后的内置岗位角色一致，INSERT OR IGNORE 保证重复执行安全。
     */
    private static void seedEnvPermissionBindings(Connection connection) throws SQLException {
        if (!hasTable(connection, "role_resource")) {
            return;
        }
        execute(connection, "INSERT OR IGNORE INTO `role_resource` (`resource_id`, `role_id`) VALUES "
            + "('perm:2d496514872f9ade33711583b728f652', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:2d496514872f9ade33711583b728f652', '032e2dd06ee11e101031f52471da0548'), "
            + "('perm:2d496514872f9ade33711583b728f652', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('perm:2d496514872f9ade33711583b728f652', 'b773189b32a11bf29673db361196063e'), "
            + "('perm:2d496514872f9ade33711583b728f652', 'd8cd106fb20ac9d83f757de063853ea6'), "
            + "('perm:2d496514872f9ade33711583b728f652', 'eb7ffe63b8460b9b58fa20cbb0509872'), "
            + "('perm:2d496514872f9ade33711583b728f652', 'f5e801bda028c0bbbe0191886cbf96ec'), "
            + "('perm:2b62580790ab33417ddb07f6c94ac4ac', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:2b62580790ab33417ddb07f6c94ac4ac', '032e2dd06ee11e101031f52471da0548'), "
            + "('perm:2b62580790ab33417ddb07f6c94ac4ac', 'd8cd106fb20ac9d83f757de063853ea6')");
        log.info("migrate sqlite schema: seed env permission bindings");
    }

    /**
     * 内置角色体系重构（v29）：清理早期按菜单划分的 7 个内置角色及其授权，按岗位职责重建
     * 10 个内置岗位角色并重新分配菜单、接口权限点与兜底接口授权；默认组织绑定基础成员，
     * 默认管理员绑定平台超级管理员。角色 ID 与 windy.sql 种子保持一致，INSERT OR IGNORE
     * 保证迁移重复执行安全，不影响用户自建角色。
     */
    private static void rebuildBuiltinRoles(Connection connection) throws SQLException {
        if (!hasTable(connection, "role") || !hasTable(connection, "role_resource")
            || !hasTable(connection, "user_role")) {
            return;
        }
        String legacyRoleIds = "'5422e309eb7545279a3378ui706112602', '5422e309eb7545279a33787706112601', "
            + "'98322792c9f84e199b75d34ab0b4a92e', 'ea7de5d96d2e4e4992b98baef75d4238', "
            + "'7ba4833884d54607b2af7267ef09984e', 'fa16a5f788784e25a280fb6adadfc831', "
            + "'6f1b9ec0df86416186b8c0bf2732b8f0'";
        execute(connection, "DELETE FROM `role_resource` WHERE `role_id` IN (" + legacyRoleIds + ")");
        execute(connection, "DELETE FROM `user_role` WHERE `role_id` IN (" + legacyRoleIds + ")");
        execute(connection, "DELETE FROM `role` WHERE `role_id` IN (" + legacyRoleIds + ")");
        execute(connection, "INSERT OR IGNORE INTO `role` (`role_id`, `role_name`, `description`, `sort`, "
            + "`status`, `create_time`, `update_time`) VALUES "
            + "('f123e67774a97eea6b60e50c9154db09', '平台超级管理员', '平台最高权限角色：拥有全部菜单与接口权限点，负责系统配置、用户授权与环境管理，仅授予平台管理员', 1, 1, 1767000000000, 1767000000000), "
            + "('032e2dd06ee11e101031f52471da0548', '运维管理员', '负责环境管理、监控与系统配置运维，拥有环境与系统配置读写权限，不含用户授权与审计', 2, 1, 1767000000000, 1767000000000), "
            + "('3b763e7bc26893f38b9c823ff07d3703', '审计员', '仅可查看系统审计日志，只读角色，与运维管理职责分离', 3, 1, 1767000000000, 1767000000000), "
            + "('02e7cf719d46d74ab38c30bb23d1b052', '基础成员', '全员默认角色：可使用工作台、空间与效能入口，拥有需求/用例/度量只读权限', 4, 1, 1767000000000, 1767000000000), "
            + "('67a9f727b696f2287be1737291c65e0d', '产品经理', '负责需求、缺陷、迭代与看板管理，拥有需求工作项管理与用例/流水线只读权限', 5, 1, 1767000000000, 1767000000000), "
            + "('b3308a64a67e4403857afaa4c1a9d624', '开发者', '负责服务配置、流水线编排与执行、开发与预发发布，拥有服务与流水线读写执行权限', 6, 1, 1767000000000, 1767000000000), "
            + "('b773189b32a11bf29673db361196063e', '测试工程师', '负责测试用例、测试任务与缺陷管理，拥有用例读写执行与需求管理权限', 7, 1, 1767000000000, 1767000000000), "
            + "('d8cd106fb20ac9d83f757de063853ea6', '发布管理员', '负责预发/生产发布执行、制品与环境维护，拥有流水线执行、环境管理与发布配置权限，不含审批权限', 8, 1, 1767000000000, 1767000000000), "
            + "('eb7ffe63b8460b9b58fa20cbb0509872', '发布审批人', '仅负责流水线发布审批，拥有审批与只读查看权限，与发布管理员互斥以满足职责分离', 9, 1, 1767000000000, 1767000000000), "
            + "('f5e801bda028c0bbbe0191886cbf96ec', '只读访客', '各模块只读访问，适用于管理层与外部协作者查看', 10, 1, 1767000000000, 1767000000000)");
        execute(connection, "INSERT OR IGNORE INTO `role_resource` (`resource_id`, `role_id`) VALUES "
            + "('5ec9cf42c9be42c8bf5fe80becaa0b81', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('11f53ad0e5d74271acc3a54ab49fcf8f', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('d614ef76633f430f87d6a106a18c5456', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('661134052c5940bfa7352631d111a2b0', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('b154bfe0d1794d45995b43f64736ebeb', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('a2d2cb4268b9464e927ee5dde0f5f6a1', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('3b3fdf57d0144ba2b35ddbb04b205f52', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('602a55cc3cad46119ecf1cc2b3711e1d', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('445c003a63e7470ca207a81395237b90', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('ddf1ebba0d8d47adb854316a6fd734da', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('4e0d5e38ab9c49f9aac800d56faaaa62', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('afcda114c6a74bd0af2d4689bc3e291c', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('6005aa08f0654ba7a472ed141f0ac2f4', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('f56084e422ad47bd9ec6db947d0103b8', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('dd93e97155474881acfdcd85e1e82a1d', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('bc61847f6157470aa5f43357319620e4', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('14c97e8e22114ed39311c552a458bb99', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('2143e3e0ea3b4ca8a1363705e76afbbd', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('de6fc3b200e146b298afcff2c3e37da5', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('2604a737963942f6aef116217f7f2e89', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('7686bfb566964a2b93b1c076f825cca6', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('9b8f6be42458c130ce6ecc6691305a3e', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:8739478c38e9b3a4417262fb73249558', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:898e9cb68932bf5ce5528d85178efaa6', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:df76e87fe9ac561770cf9d3146cb6034', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:20a87a981e9f78e9b850a3106a2057a8', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:fbebd27a26bdf7509e5398f1cebfdf1d', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:833e3c79a556eaceb3deb24185051a02', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:da6eb1b3caf5c4f0c63800a9f2ca2c45', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:849f4797aa3f39bf5a3636264ee2dfa2', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:f6596f12d9475b93277f6652cf34a5f9', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:25f4aeedba709f796bd5cd1c92b251ce', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:b7d6622ebcadcc5f9031ebd512b20194', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:4751008a56886a7b5688b66071afd61c', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:a956e72a5b417714038e7059cc358569', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:e5000e2b3ee76adcbe28afc5869191c9', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:2d496514872f9ade33711583b728f652', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:2b62580790ab33417ddb07f6c94ac4ac', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:dd6f52e4b2ba6ae28784e920ce966ce5', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:e99fb6d438716a8e0d05a035c33d7f81', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('perm:79052a820e9acb1bf9719fe67058bafe', 'f123e67774a97eea6b60e50c9154db09'), "
            + "('bc61847f6157470aa5f43357319620e4', '032e2dd06ee11e101031f52471da0548'), "
            + "('5ec9cf42c9be42c8bf5fe80becaa0b81', '032e2dd06ee11e101031f52471da0548'), "
            + "('11f53ad0e5d74271acc3a54ab49fcf8f', '032e2dd06ee11e101031f52471da0548'), "
            + "('a2d2cb4268b9464e927ee5dde0f5f6a1', '032e2dd06ee11e101031f52471da0548'), "
            + "('2604a737963942f6aef116217f7f2e89', '032e2dd06ee11e101031f52471da0548'), "
            + "('afcda114c6a74bd0af2d4689bc3e291c', '032e2dd06ee11e101031f52471da0548'), "
            + "('f56084e422ad47bd9ec6db947d0103b8', '032e2dd06ee11e101031f52471da0548'), "
            + "('dd93e97155474881acfdcd85e1e82a1d', '032e2dd06ee11e101031f52471da0548'), "
            + "('perm:e99fb6d438716a8e0d05a035c33d7f81', '032e2dd06ee11e101031f52471da0548'), "
            + "('perm:79052a820e9acb1bf9719fe67058bafe', '032e2dd06ee11e101031f52471da0548'), "
            + "('perm:2d496514872f9ade33711583b728f652', '032e2dd06ee11e101031f52471da0548'), "
            + "('perm:2b62580790ab33417ddb07f6c94ac4ac', '032e2dd06ee11e101031f52471da0548'), "
            + "('perm:dd6f52e4b2ba6ae28784e920ce966ce5', '032e2dd06ee11e101031f52471da0548'), "
            + "('perm:f6596f12d9475b93277f6652cf34a5f9', '032e2dd06ee11e101031f52471da0548'), "
            + "('perm:a956e72a5b417714038e7059cc358569', '032e2dd06ee11e101031f52471da0548'), "
            + "('perm:20a87a981e9f78e9b850a3106a2057a8', '032e2dd06ee11e101031f52471da0548'), "
            + "('perm:833e3c79a556eaceb3deb24185051a02', '032e2dd06ee11e101031f52471da0548'), "
            + "('2604a737963942f6aef116217f7f2e89', '3b763e7bc26893f38b9c823ff07d3703'), "
            + "('9b8f6be42458c130ce6ecc6691305a3e', '3b763e7bc26893f38b9c823ff07d3703'), "
            + "('perm:df76e87fe9ac561770cf9d3146cb6034', '3b763e7bc26893f38b9c823ff07d3703'), "
            + "('bc61847f6157470aa5f43357319620e4', '02e7cf719d46d74ab38c30bb23d1b052'), "
            + "('5ec9cf42c9be42c8bf5fe80becaa0b81', '02e7cf719d46d74ab38c30bb23d1b052'), "
            + "('11f53ad0e5d74271acc3a54ab49fcf8f', '02e7cf719d46d74ab38c30bb23d1b052'), "
            + "('afcda114c6a74bd0af2d4689bc3e291c', '02e7cf719d46d74ab38c30bb23d1b052'), "
            + "('perm:20a87a981e9f78e9b850a3106a2057a8', '02e7cf719d46d74ab38c30bb23d1b052'), "
            + "('perm:833e3c79a556eaceb3deb24185051a02', '02e7cf719d46d74ab38c30bb23d1b052'), "
            + "('perm:dd6f52e4b2ba6ae28784e920ce966ce5', '02e7cf719d46d74ab38c30bb23d1b052'), "
            + "('bc61847f6157470aa5f43357319620e4', '67a9f727b696f2287be1737291c65e0d'), "
            + "('5ec9cf42c9be42c8bf5fe80becaa0b81', '67a9f727b696f2287be1737291c65e0d'), "
            + "('11f53ad0e5d74271acc3a54ab49fcf8f', '67a9f727b696f2287be1737291c65e0d'), "
            + "('afcda114c6a74bd0af2d4689bc3e291c', '67a9f727b696f2287be1737291c65e0d'), "
            + "('perm:20a87a981e9f78e9b850a3106a2057a8', '67a9f727b696f2287be1737291c65e0d'), "
            + "('perm:fbebd27a26bdf7509e5398f1cebfdf1d', '67a9f727b696f2287be1737291c65e0d'), "
            + "('perm:833e3c79a556eaceb3deb24185051a02', '67a9f727b696f2287be1737291c65e0d'), "
            + "('perm:f6596f12d9475b93277f6652cf34a5f9', '67a9f727b696f2287be1737291c65e0d'), "
            + "('perm:dd6f52e4b2ba6ae28784e920ce966ce5', '67a9f727b696f2287be1737291c65e0d'), "
            + "('bc61847f6157470aa5f43357319620e4', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('5ec9cf42c9be42c8bf5fe80becaa0b81', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('11f53ad0e5d74271acc3a54ab49fcf8f', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('14c97e8e22114ed39311c552a458bb99', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('d614ef76633f430f87d6a106a18c5456', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('661134052c5940bfa7352631d111a2b0', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('2143e3e0ea3b4ca8a1363705e76afbbd', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('3b3fdf57d0144ba2b35ddbb04b205f52', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('a2d2cb4268b9464e927ee5dde0f5f6a1', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('afcda114c6a74bd0af2d4689bc3e291c', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('perm:a956e72a5b417714038e7059cc358569', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('perm:e5000e2b3ee76adcbe28afc5869191c9', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('perm:f6596f12d9475b93277f6652cf34a5f9', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('perm:25f4aeedba709f796bd5cd1c92b251ce', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('perm:b7d6622ebcadcc5f9031ebd512b20194', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('perm:20a87a981e9f78e9b850a3106a2057a8', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('perm:fbebd27a26bdf7509e5398f1cebfdf1d', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('perm:833e3c79a556eaceb3deb24185051a02', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('perm:2d496514872f9ade33711583b728f652', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('perm:dd6f52e4b2ba6ae28784e920ce966ce5', 'b3308a64a67e4403857afaa4c1a9d624'), "
            + "('bc61847f6157470aa5f43357319620e4', 'b773189b32a11bf29673db361196063e'), "
            + "('5ec9cf42c9be42c8bf5fe80becaa0b81', 'b773189b32a11bf29673db361196063e'), "
            + "('11f53ad0e5d74271acc3a54ab49fcf8f', 'b773189b32a11bf29673db361196063e'), "
            + "('de6fc3b200e146b298afcff2c3e37da5', 'b773189b32a11bf29673db361196063e'), "
            + "('602a55cc3cad46119ecf1cc2b3711e1d', 'b773189b32a11bf29673db361196063e'), "
            + "('445c003a63e7470ca207a81395237b90', 'b773189b32a11bf29673db361196063e'), "
            + "('ddf1ebba0d8d47adb854316a6fd734da', 'b773189b32a11bf29673db361196063e'), "
            + "('4e0d5e38ab9c49f9aac800d56faaaa62', 'b773189b32a11bf29673db361196063e'), "
            + "('a2d2cb4268b9464e927ee5dde0f5f6a1', 'b773189b32a11bf29673db361196063e'), "
            + "('afcda114c6a74bd0af2d4689bc3e291c', 'b773189b32a11bf29673db361196063e'), "
            + "('perm:833e3c79a556eaceb3deb24185051a02', 'b773189b32a11bf29673db361196063e'), "
            + "('perm:da6eb1b3caf5c4f0c63800a9f2ca2c45', 'b773189b32a11bf29673db361196063e'), "
            + "('perm:849f4797aa3f39bf5a3636264ee2dfa2', 'b773189b32a11bf29673db361196063e'), "
            + "('perm:20a87a981e9f78e9b850a3106a2057a8', 'b773189b32a11bf29673db361196063e'), "
            + "('perm:fbebd27a26bdf7509e5398f1cebfdf1d', 'b773189b32a11bf29673db361196063e'), "
            + "('perm:f6596f12d9475b93277f6652cf34a5f9', 'b773189b32a11bf29673db361196063e'), "
            + "('perm:a956e72a5b417714038e7059cc358569', 'b773189b32a11bf29673db361196063e'), "
            + "('perm:2d496514872f9ade33711583b728f652', 'b773189b32a11bf29673db361196063e'), "
            + "('perm:dd6f52e4b2ba6ae28784e920ce966ce5', 'b773189b32a11bf29673db361196063e'), "
            + "('bc61847f6157470aa5f43357319620e4', 'd8cd106fb20ac9d83f757de063853ea6'), "
            + "('5ec9cf42c9be42c8bf5fe80becaa0b81', 'd8cd106fb20ac9d83f757de063853ea6'), "
            + "('11f53ad0e5d74271acc3a54ab49fcf8f', 'd8cd106fb20ac9d83f757de063853ea6'), "
            + "('a2d2cb4268b9464e927ee5dde0f5f6a1', 'd8cd106fb20ac9d83f757de063853ea6'), "
            + "('2143e3e0ea3b4ca8a1363705e76afbbd', 'd8cd106fb20ac9d83f757de063853ea6'), "
            + "('3b3fdf57d0144ba2b35ddbb04b205f52', 'd8cd106fb20ac9d83f757de063853ea6'), "
            + "('2604a737963942f6aef116217f7f2e89', 'd8cd106fb20ac9d83f757de063853ea6'), "
            + "('f56084e422ad47bd9ec6db947d0103b8', 'd8cd106fb20ac9d83f757de063853ea6'), "
            + "('afcda114c6a74bd0af2d4689bc3e291c', 'd8cd106fb20ac9d83f757de063853ea6'), "
            + "('perm:f6596f12d9475b93277f6652cf34a5f9', 'd8cd106fb20ac9d83f757de063853ea6'), "
            + "('perm:25f4aeedba709f796bd5cd1c92b251ce', 'd8cd106fb20ac9d83f757de063853ea6'), "
            + "('perm:b7d6622ebcadcc5f9031ebd512b20194', 'd8cd106fb20ac9d83f757de063853ea6'), "
            + "('perm:2d496514872f9ade33711583b728f652', 'd8cd106fb20ac9d83f757de063853ea6'), "
            + "('perm:2b62580790ab33417ddb07f6c94ac4ac', 'd8cd106fb20ac9d83f757de063853ea6'), "
            + "('perm:a956e72a5b417714038e7059cc358569', 'd8cd106fb20ac9d83f757de063853ea6'), "
            + "('perm:20a87a981e9f78e9b850a3106a2057a8', 'd8cd106fb20ac9d83f757de063853ea6'), "
            + "('perm:dd6f52e4b2ba6ae28784e920ce966ce5', 'd8cd106fb20ac9d83f757de063853ea6'), "
            + "('bc61847f6157470aa5f43357319620e4', 'eb7ffe63b8460b9b58fa20cbb0509872'), "
            + "('5ec9cf42c9be42c8bf5fe80becaa0b81', 'eb7ffe63b8460b9b58fa20cbb0509872'), "
            + "('11f53ad0e5d74271acc3a54ab49fcf8f', 'eb7ffe63b8460b9b58fa20cbb0509872'), "
            + "('a2d2cb4268b9464e927ee5dde0f5f6a1', 'eb7ffe63b8460b9b58fa20cbb0509872'), "
            + "('perm:4751008a56886a7b5688b66071afd61c', 'eb7ffe63b8460b9b58fa20cbb0509872'), "
            + "('perm:f6596f12d9475b93277f6652cf34a5f9', 'eb7ffe63b8460b9b58fa20cbb0509872'), "
            + "('perm:a956e72a5b417714038e7059cc358569', 'eb7ffe63b8460b9b58fa20cbb0509872'), "
            + "('perm:2d496514872f9ade33711583b728f652', 'eb7ffe63b8460b9b58fa20cbb0509872'), "
            + "('bc61847f6157470aa5f43357319620e4', 'f5e801bda028c0bbbe0191886cbf96ec'), "
            + "('5ec9cf42c9be42c8bf5fe80becaa0b81', 'f5e801bda028c0bbbe0191886cbf96ec'), "
            + "('11f53ad0e5d74271acc3a54ab49fcf8f', 'f5e801bda028c0bbbe0191886cbf96ec'), "
            + "('14c97e8e22114ed39311c552a458bb99', 'f5e801bda028c0bbbe0191886cbf96ec'), "
            + "('d614ef76633f430f87d6a106a18c5456', 'f5e801bda028c0bbbe0191886cbf96ec'), "
            + "('661134052c5940bfa7352631d111a2b0', 'f5e801bda028c0bbbe0191886cbf96ec'), "
            + "('a2d2cb4268b9464e927ee5dde0f5f6a1', 'f5e801bda028c0bbbe0191886cbf96ec'), "
            + "('afcda114c6a74bd0af2d4689bc3e291c', 'f5e801bda028c0bbbe0191886cbf96ec'), "
            + "('perm:20a87a981e9f78e9b850a3106a2057a8', 'f5e801bda028c0bbbe0191886cbf96ec'), "
            + "('perm:833e3c79a556eaceb3deb24185051a02', 'f5e801bda028c0bbbe0191886cbf96ec'), "
            + "('perm:f6596f12d9475b93277f6652cf34a5f9', 'f5e801bda028c0bbbe0191886cbf96ec'), "
            + "('perm:a956e72a5b417714038e7059cc358569', 'f5e801bda028c0bbbe0191886cbf96ec'), "
            + "('perm:2d496514872f9ade33711583b728f652', 'f5e801bda028c0bbbe0191886cbf96ec'), "
            + "('perm:dd6f52e4b2ba6ae28784e920ce966ce5', 'f5e801bda028c0bbbe0191886cbf96ec')");
        execute(connection, "INSERT OR IGNORE INTO `user_role` (`user_id`, `role_id`) VALUES "
            + "('6af9723bf78445b1a2c2948bc04d97c8', '02e7cf719d46d74ab38c30bb23d1b052'), "
            + "('d595a3d55b4e47978dd25cb8acb3e753', 'f123e67774a97eea6b60e50c9154db09')");
        log.info("migrate sqlite schema: rebuild builtin roles");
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
