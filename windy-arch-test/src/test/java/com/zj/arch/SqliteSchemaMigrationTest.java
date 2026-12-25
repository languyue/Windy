package com.zj.arch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zaxxer.hikari.HikariDataSource;
import com.zj.infrastructure.config.SqliteDataSourceFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 存量 SQLite 库的列删除迁移守卫。
 *
 * <p>sqlite-jdbc 3.34 不支持 ALTER TABLE DROP COLUMN，feature_info 移除 test_step
 * 时通过重建表完成，需要确保数据与索引不丢失。</p>
 */
class SqliteSchemaMigrationTest {

  @TempDir
  Path tempDir;

  @Test
  void migrateDropsFeatureInfoTestStepAndKeepsRows() throws Exception {
    Path database = tempDir.resolve("legacy.db");
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
        Statement statement = connection.createStatement()) {
      statement.execute("CREATE TABLE `feature_info` ("
          + "`id` INTEGER NOT NULL,"
          + "`test_case_id` TEXT NOT NULL DEFAULT '',"
          + "`feature_id` TEXT NOT NULL DEFAULT '',"
          + "`feature_name` TEXT DEFAULT NULL,"
          + "`test_step` TEXT DEFAULT NULL,"
          + "`parent_id` TEXT DEFAULT NULL,"
          + "`feature_type` INTEGER NOT NULL DEFAULT '1',"
          + "`status` INTEGER NOT NULL DEFAULT '1',"
          + "`create_time` INTEGER NOT NULL,"
          + "`update_time` INTEGER DEFAULT NULL,"
          + "`sort_order` INTEGER DEFAULT '1',"
          + "`description` TEXT DEFAULT NULL,"
          + "PRIMARY KEY (id))");
      statement.execute("CREATE UNIQUE INDEX `feature_info_uk_feature_id` ON `feature_info` (feature_id)");
      statement.execute("CREATE INDEX `feature_info_idx_test_case_id` ON `feature_info` (test_case_id)");
      statement.execute("INSERT INTO `feature_info` VALUES "
          + "(1,'case-1','feature-1','用例一','旧步骤',NULL,1,1,100,100,1,'描述')");
      statement.execute("PRAGMA user_version = 13");
    }

    HikariDataSource dataSource = (HikariDataSource) SqliteDataSourceFactory.create(database, true);
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      try (ResultSet resultSet = statement.executeQuery("PRAGMA table_info(`feature_info`)")) {
        boolean hasTestStep = false;
        while (resultSet.next()) {
          if ("test_step".equalsIgnoreCase(resultSet.getString("name"))) {
            hasTestStep = true;
          }
        }
        assertFalse(hasTestStep, "迁移后 feature_info 不应再包含 test_step 列");
      }
      try (ResultSet resultSet = statement.executeQuery(
          "SELECT feature_name, description FROM `feature_info` WHERE feature_id='feature-1'")) {
        assertTrue(resultSet.next(), "迁移后应保留原 feature_info 数据");
        assertEquals("用例一", resultSet.getString(1));
        assertEquals("描述", resultSet.getString(2));
      }
      try (ResultSet resultSet = statement.executeQuery("PRAGMA user_version")) {
        assertTrue(resultSet.next());
        assertEquals(29, resultSet.getInt(1));
      }
    } finally {
      dataSource.close();
    }
  }

  @Test
  void migrateSeedsAuditMenuResourceAndRoleBindingForLegacyDatabase() throws Exception {
    Path database = tempDir.resolve("legacy-audit.db");
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
        Statement statement = connection.createStatement()) {
      statement.execute("CREATE TABLE `user` ("
          + "`id` INTEGER NOT NULL PRIMARY KEY, `user_id` TEXT, `user_name` TEXT, "
          + "`nick_name` TEXT, `password` TEXT, `salt` TEXT, `password_reset_required` INTEGER, "
          + "`status` INTEGER, `create_time` INTEGER, `update_time` INTEGER, `group_id` TEXT, "
          + "`password_update_time` INTEGER, `last_login_time` INTEGER, `last_login_ip` TEXT, "
          + "`lock_until` INTEGER, `password_expire_time` INTEGER)");
      statement.execute("INSERT INTO `user` VALUES "
          + "(1,'u1','legacy','旧用户','pwd',NULL,0,1,1,1,NULL,NULL,NULL,NULL,NULL,NULL)");
      statement.execute("CREATE TABLE `resource` ("
          + "`id` INTEGER NOT NULL PRIMARY KEY, `resource_id` TEXT NOT NULL DEFAULT '', "
          + "`resource_name` TEXT NOT NULL, `parent_id` TEXT DEFAULT NULL, "
          + "`sort_order` INTEGER DEFAULT NULL, `content` TEXT DEFAULT NULL, "
          + "`visible` INTEGER NOT NULL DEFAULT '1', `icon` TEXT DEFAULT NULL, "
          + "`create_time` INTEGER NOT NULL, `update_time` INTEGER NOT NULL, "
          + "`operate` TEXT DEFAULT NULL, `resource_type` INTEGER NOT NULL DEFAULT '1')");
      statement.execute("CREATE UNIQUE INDEX `resource_uk_resource_id` ON `resource` (`resource_id`)");
      statement.execute("CREATE TABLE `role_resource` ("
          + "`resource_id` TEXT NOT NULL, `role_id` TEXT NOT NULL, "
          + "PRIMARY KEY (`resource_id`,`role_id`))");
      statement.execute("PRAGMA user_version = 17");
    }

    HikariDataSource dataSource = (HikariDataSource) SqliteDataSourceFactory.create(database, true);
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      try (ResultSet resultSet = statement.executeQuery(
          "SELECT count(*) FROM `resource` WHERE resource_id='9b8f6be42458c130ce6ecc6691305a3e'"
              + " AND content='m10021'")) {
        assertTrue(resultSet.next());
        assertEquals(1, resultSet.getInt(1), "迁移后应补种系统审计菜单资源");
      }
      try (ResultSet resultSet = statement.executeQuery(
          "SELECT count(*) FROM `role_resource` WHERE role_id='3b763e7bc26893f38b9c823ff07d3703'"
              + " AND resource_id IN ('9b8f6be42458c130ce6ecc6691305a3e', "
              + "'perm:df76e87fe9ac561770cf9d3146cb6034')")) {
        assertTrue(resultSet.next());
        assertEquals(2, resultSet.getInt(1), "迁移后应补种审计员角色的审计菜单与权限点绑定");
      }
      try (ResultSet resultSet = statement.executeQuery("PRAGMA user_version")) {
        assertTrue(resultSet.next());
        assertEquals(29, resultSet.getInt(1));
      }
      assertUserSecurityColumns(statement);
    } finally {
      dataSource.close();
    }
  }

  @Test
  void migrateAddsUserSecurityColumnsAndPasswordResetRequestTable() throws Exception {
    Path database = tempDir.resolve("legacy-v18.db");
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
        Statement statement = connection.createStatement()) {
      statement.execute("CREATE TABLE `user` ("
          + "`id` INTEGER NOT NULL PRIMARY KEY, `user_id` TEXT, `user_name` TEXT, "
          + "`nick_name` TEXT, `password` TEXT, `salt` TEXT, `password_reset_required` INTEGER, "
          + "`status` INTEGER, `create_time` INTEGER, `update_time` INTEGER, `group_id` TEXT, "
          + "`password_update_time` INTEGER)");
      statement.execute("INSERT INTO `user` VALUES "
          + "(1,'u1','legacy','旧用户','pwd',NULL,0,1,1,1,NULL,1)");
      statement.execute("PRAGMA user_version = 18");
    }

    HikariDataSource dataSource = (HikariDataSource) SqliteDataSourceFactory.create(database, true);
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      assertUserSecurityColumns(statement);
      try (ResultSet resultSet = statement.executeQuery(
          "SELECT user_name FROM `user` WHERE user_id='u1'")) {
        assertTrue(resultSet.next(), "迁移后应保留原 user 数据");
        assertEquals("legacy", resultSet.getString(1));
      }
      try (ResultSet resultSet = statement.executeQuery(
          "SELECT count(*) FROM sqlite_master WHERE type='table' AND name='password_reset_request'")) {
        assertTrue(resultSet.next());
        assertEquals(1, resultSet.getInt(1), "迁移后应存在 password_reset_request 表");
      }
      assertTrue(hasColumn(statement, "password_reset_request", "handle_by_name"),
          "password_reset_request 表应包含 handle_by_name 列");
      try (ResultSet resultSet = statement.executeQuery("PRAGMA user_version")) {
        assertTrue(resultSet.next());
        assertEquals(29, resultSet.getInt(1));
      }
    } finally {
      dataSource.close();
    }
  }

  @Test
  void migrateAddsHandleByNameToLegacyPasswordResetRequest() throws Exception {
    Path database = tempDir.resolve("legacy-v19-ticket.db");
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
        Statement statement = connection.createStatement()) {
      statement.execute("CREATE TABLE `user` ("
          + "`id` INTEGER NOT NULL PRIMARY KEY, `user_id` TEXT, `user_name` TEXT, "
          + "`nick_name` TEXT, `password` TEXT, `salt` TEXT, `password_reset_required` INTEGER, "
          + "`status` INTEGER, `create_time` INTEGER, `update_time` INTEGER, `group_id` TEXT, "
          + "`password_update_time` INTEGER, `last_login_time` INTEGER, `last_login_ip` TEXT, "
          + "`lock_until` INTEGER, `password_expire_time` INTEGER)");
      statement.execute("INSERT INTO `user` VALUES "
          + "(1,'u1','legacy','旧用户','pwd',NULL,0,1,1,1,NULL,1,NULL,NULL,NULL,NULL)");
      statement.execute("CREATE TABLE `password_reset_request` ("
          + "`id` INTEGER NOT NULL, `request_id` TEXT NOT NULL, `user_id` TEXT NOT NULL, "
          + "`user_name` TEXT NOT NULL, `status` INTEGER NOT NULL DEFAULT '0', "
          + "`request_ip` TEXT DEFAULT NULL, `handle_by` TEXT DEFAULT NULL, "
          + "`remark` TEXT DEFAULT NULL, `create_time` INTEGER NOT NULL, "
          + "`update_time` INTEGER NOT NULL, PRIMARY KEY (id))");
      statement.execute("INSERT INTO `password_reset_request` VALUES "
          + "(1,'r1','u1','legacy',1,'127.0.0.1','u1','已核实',1,1)");
      statement.execute("PRAGMA user_version = 19");
    }

    HikariDataSource dataSource = (HikariDataSource) SqliteDataSourceFactory.create(database, true);
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      assertTrue(hasColumn(statement, "password_reset_request", "handle_by_name"),
          "迁移后 password_reset_request 应新增 handle_by_name 列");
      try (ResultSet resultSet = statement.executeQuery(
          "SELECT handle_by, handle_by_name FROM `password_reset_request` WHERE request_id='r1'")) {
        assertTrue(resultSet.next(), "迁移后应保留原 password_reset_request 数据");
        assertEquals("u1", resultSet.getString(1));
        assertEquals("旧用户", resultSet.getString(2), "迁移后应按处理人回填处理人昵称");
      }
      try (ResultSet resultSet = statement.executeQuery("PRAGMA user_version")) {
        assertTrue(resultSet.next());
        assertEquals(29, resultSet.getInt(1));
      }
    } finally {
      dataSource.close();
    }
  }

  @Test
  void migrateDropsLegacyEnvironmentTableAndCreatesNewEnvironmentTables() throws Exception {
    Path database = tempDir.resolve("legacy-v20-env.db");
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
        Statement statement = connection.createStatement()) {
      statement.execute("CREATE TABLE `user` ("
          + "`id` INTEGER NOT NULL PRIMARY KEY, `user_id` TEXT, `user_name` TEXT, "
          + "`nick_name` TEXT, `password` TEXT, `salt` TEXT, `password_reset_required` INTEGER, "
          + "`status` INTEGER, `create_time` INTEGER, `update_time` INTEGER, `group_id` TEXT, "
          + "`password_update_time` INTEGER, `last_login_time` INTEGER, `last_login_ip` TEXT, "
          + "`lock_until` INTEGER, `password_expire_time` INTEGER)");
      statement.execute("INSERT INTO `user` VALUES "
          + "(1,'u1','legacy','旧用户','pwd',NULL,0,1,1,1,NULL,1,NULL,NULL,NULL,NULL)");
      statement.execute("CREATE TABLE `environment` ("
          + "`id` INTEGER NOT NULL, `env_id` TEXT NOT NULL, `env_name` TEXT NOT NULL, "
          + "`env_status` INTEGER DEFAULT NULL, `env_type` INTEGER NOT NULL DEFAULT '1', "
          + "`env_params` TEXT, `create_time` INTEGER NOT NULL, `update_time` INTEGER DEFAULT NULL, "
          + "PRIMARY KEY (id))");
      statement.execute("CREATE UNIQUE INDEX `environment_uk_env_name` ON `environment` (env_name)");
      statement.execute("INSERT INTO `environment` VALUES "
          + "(1,'legacy-env','旧环境',1,1,'{}',1,1)");
      statement.execute("PRAGMA user_version = 20");
    }

    HikariDataSource dataSource = (HikariDataSource) SqliteDataSourceFactory.create(database, true);
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      assertTrue(hasColumn(statement, "environment", "env_code"),
          "迁移后 environment 应包含 env_code 列");
      assertTrue(hasColumn(statement, "environment", "env_category"),
          "迁移后 environment 应包含 env_category 列");
      assertTrue(hasColumn(statement, "environment", "fallback_mode"),
          "迁移后 environment 应包含 fallback_mode 列");
      try (ResultSet resultSet = statement.executeQuery(
          "SELECT count(*) FROM `environment` WHERE env_id='legacy-env'")) {
        assertTrue(resultSet.next());
        assertEquals(0, resultSet.getInt(1), "旧 environment 数据应被清空");
      }
      try (ResultSet resultSet = statement.executeQuery(
          "SELECT count(*) FROM `environment` WHERE env_id='1d2f6a32872b42688dddb6f6cbd29b6b' "
              + "AND env_code='dev'")) {
        assertTrue(resultSet.next());
        assertEquals(1, resultSet.getInt(1), "升级后应补种默认 SSH 开发环境");
      }
      String[] tables = {"environment_member", "environment_variable", "environment_app",
          "environment_deploy_record", "environment_renew_log", "environment_port"};
      for (String table : tables) {
        try (ResultSet resultSet = statement.executeQuery(
            "SELECT count(*) FROM sqlite_master WHERE type='table' AND name='" + table + "'")) {
          assertTrue(resultSet.next());
          assertEquals(1, resultSet.getInt(1), "迁移后应存在 " + table + " 表");
        }
      }
      try (ResultSet resultSet = statement.executeQuery("PRAGMA user_version")) {
        assertTrue(resultSet.next());
        assertEquals(29, resultSet.getInt(1));
      }
    } finally {
      dataSource.close();
    }
  }

  @Test
  void migrateAddsStageSnapshotColumnToLegacyPipelineHistory() throws Exception {
    Path database = tempDir.resolve("legacy-v21-history.db");
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
        Statement statement = connection.createStatement()) {
      statement.execute("CREATE TABLE `user` ("
          + "`id` INTEGER NOT NULL PRIMARY KEY, `user_id` TEXT, `user_name` TEXT, "
          + "`nick_name` TEXT, `password` TEXT, `salt` TEXT, `password_reset_required` INTEGER, "
          + "`status` INTEGER, `create_time` INTEGER, `update_time` INTEGER, `group_id` TEXT, "
          + "`password_update_time` INTEGER, `last_login_time` INTEGER, `last_login_ip` TEXT, "
          + "`lock_until` INTEGER, `password_expire_time` INTEGER)");
      statement.execute("INSERT INTO `user` VALUES "
          + "(1,'u1','legacy','旧用户','pwd',NULL,0,1,1,1,NULL,NULL,NULL,NULL,NULL,NULL)");
      statement.execute("CREATE TABLE `pipeline_history` ("
          + "`id` INTEGER NOT NULL, `history_id` TEXT NOT NULL, `pipeline_id` TEXT NOT NULL, "
          + "`service_id` TEXT DEFAULT NULL, `scope` TEXT DEFAULT NULL, `stage` TEXT DEFAULT NULL, "
          + "`pipeline_name` TEXT DEFAULT NULL, `branch` TEXT NOT NULL, `config` TEXT DEFAULT '', "
          + "`pipeline_status` INTEGER NOT NULL, `executor` TEXT DEFAULT NULL, "
          + "`commit_id` TEXT DEFAULT NULL, `commit_user` TEXT DEFAULT NULL, "
          + "`commit_message` TEXT DEFAULT NULL, `artifact_id` TEXT DEFAULT NULL, "
          + "`artifact_version` TEXT DEFAULT NULL, `artifact_type` TEXT DEFAULT NULL, "
          + "`artifact_digest` TEXT DEFAULT NULL, `current_stage_id` TEXT DEFAULT NULL, "
          + "`start_time` INTEGER DEFAULT NULL, `end_time` INTEGER DEFAULT NULL, "
          + "`duration` INTEGER DEFAULT NULL, `trigger_type` INTEGER DEFAULT NULL, "
          + "`create_time` INTEGER NOT NULL, `update_time` INTEGER DEFAULT NULL, PRIMARY KEY (id))");
      statement.execute("INSERT INTO `pipeline_history` (`id`, `history_id`, `pipeline_id`, "
          + "`pipeline_name`, `branch`, `config`, `pipeline_status`, `current_stage_id`, "
          + "`create_time`, `update_time`) VALUES (1,'h-legacy','p1','旧流水线','main','',2,'stage-1',1,1)");
      statement.execute("PRAGMA user_version = 21");
    }

    HikariDataSource dataSource = (HikariDataSource) SqliteDataSourceFactory.create(database, true);
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      assertTrue(hasColumn(statement, "pipeline_history", "stage_snapshot"),
          "迁移后 pipeline_history 应新增 stage_snapshot 列");
      try (ResultSet resultSet = statement.executeQuery(
          "SELECT history_id, stage_snapshot FROM `pipeline_history` WHERE history_id='h-legacy'")) {
        assertTrue(resultSet.next(), "迁移后应保留原 pipeline_history 数据");
        assertEquals("h-legacy", resultSet.getString(1));
        assertNull(resultSet.getString(2), "老历史没有阶段快照，保持为空走当前编排回退");
      }
      try (ResultSet resultSet = statement.executeQuery("PRAGMA user_version")) {
        assertTrue(resultSet.next());
        assertEquals(29, resultSet.getInt(1));
      }
    } finally {
      dataSource.close();
    }
  }

  @Test
  void migrateAddsParallelPrColumnsAndCreatesPrTables() throws Exception {
    Path database = tempDir.resolve("legacy-v23-pr.db");
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
        Statement statement = connection.createStatement()) {
      statement.execute("CREATE TABLE `user` ("
          + "`id` INTEGER NOT NULL PRIMARY KEY, `user_id` TEXT, `user_name` TEXT, "
          + "`nick_name` TEXT, `password` TEXT, `salt` TEXT, `password_reset_required` INTEGER, "
          + "`status` INTEGER, `create_time` INTEGER, `update_time` INTEGER, `group_id` TEXT, "
          + "`password_update_time` INTEGER, `last_login_time` INTEGER, `last_login_ip` TEXT, "
          + "`lock_until` INTEGER, `password_expire_time` INTEGER)");
      statement.execute("INSERT INTO `user` VALUES "
          + "(1,'u1','legacy','旧用户','pwd',NULL,0,1,1,1,NULL,NULL,NULL,NULL,NULL,NULL)");
      statement.execute("CREATE TABLE `pipeline_node` ("
          + "`id` INTEGER NOT NULL, `node_id` TEXT NOT NULL, `stage_id` TEXT NOT NULL, "
          + "`pipeline_id` TEXT NOT NULL, `node_name` TEXT NOT NULL, `type` INTEGER, "
          + "`config` TEXT, `create_time` INTEGER NOT NULL, `update_time` INTEGER NOT NULL, "
          + "`sort_order` INTEGER, PRIMARY KEY (id))");
      statement.execute("INSERT INTO `pipeline_node` VALUES "
          + "(1,'n1','s1','p1','代码构建',1,'{}',1,1,1)");
      statement.execute("CREATE TABLE `pipeline_history` ("
          + "`id` INTEGER NOT NULL, `history_id` TEXT NOT NULL, `pipeline_id` TEXT NOT NULL, "
          + "`service_id` TEXT DEFAULT NULL, `scope` TEXT DEFAULT NULL, `stage` TEXT DEFAULT NULL, "
          + "`pipeline_name` TEXT DEFAULT NULL, `branch` TEXT NOT NULL, `config` TEXT DEFAULT '', "
          + "`pipeline_status` INTEGER NOT NULL, `executor` TEXT DEFAULT NULL, "
          + "`commit_id` TEXT DEFAULT NULL, `commit_user` TEXT DEFAULT NULL, "
          + "`commit_message` TEXT DEFAULT NULL, `artifact_id` TEXT DEFAULT NULL, "
          + "`artifact_version` TEXT DEFAULT NULL, `artifact_type` TEXT DEFAULT NULL, "
          + "`artifact_digest` TEXT DEFAULT NULL, `current_stage_id` TEXT DEFAULT NULL, "
          + "`stage_snapshot` TEXT DEFAULT NULL, `start_time` INTEGER DEFAULT NULL, "
          + "`end_time` INTEGER DEFAULT NULL, `duration` INTEGER DEFAULT NULL, "
          + "`trigger_type` INTEGER DEFAULT NULL, `create_time` INTEGER NOT NULL, "
          + "`update_time` INTEGER DEFAULT NULL, PRIMARY KEY (id))");
      statement.execute("INSERT INTO `pipeline_history` (`id`, `history_id`, `pipeline_id`, "
          + "`branch`, `pipeline_status`, `create_time`, `update_time`) "
          + "VALUES (1,'h1','p1','main',2,1,1)");
      statement.execute("CREATE TABLE `node_bind` ("
          + "`id` INTEGER NOT NULL PRIMARY KEY, `node_id` TEXT NOT NULL, `node_name` TEXT NOT NULL, "
          + "`user_id` TEXT, `description` TEXT, `create_time` INTEGER NOT NULL, "
          + "`update_time` INTEGER)");
      statement.execute("CREATE TABLE `pipeline_action` ("
          + "`id` INTEGER NOT NULL PRIMARY KEY, `action_id` TEXT NOT NULL, "
          + "`action_name` TEXT NOT NULL, `node_id` TEXT, `action_url` TEXT, "
          + "`param_detail` TEXT, `query_url` TEXT, `result` TEXT, `description` TEXT, "
          + "`execute_type` TEXT NOT NULL, `create_time` INTEGER NOT NULL, "
          + "`update_time` INTEGER, `headers` TEXT, `query_expression` TEXT, `body_type` TEXT)");
      statement.execute("PRAGMA user_version = 23");
    }

    HikariDataSource dataSource = (HikariDataSource) SqliteDataSourceFactory.create(database, true);
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      assertTrue(hasColumn(statement, "pipeline_node", "parallel"),
          "迁移后 pipeline_node 应新增 parallel 列");
      assertTrue(hasColumn(statement, "pipeline_history", "pr_id"),
          "迁移后 pipeline_history 应新增 pr_id 列");
      assertTrue(hasColumn(statement, "pipeline_action", "method"),
          "迁移后 pipeline_action 应新增 method 列");
      assertTrue(hasColumn(statement, "pipeline_action", "script"),
          "迁移后 pipeline_action 应新增 script 列");
      try (ResultSet resultSet = statement.executeQuery(
          "SELECT parallel FROM `pipeline_node` WHERE node_id='n1'")) {
        assertTrue(resultSet.next(), "迁移后应保留原 pipeline_node 数据");
        assertEquals(0, resultSet.getInt(1), "存量节点默认串行执行");
      }
      String[] tables = {"pipeline_pr", "webhook_delivery"};
      for (String table : tables) {
        try (ResultSet resultSet = statement.executeQuery(
            "SELECT count(*) FROM sqlite_master WHERE type='table' AND name='" + table + "'")) {
          assertTrue(resultSet.next());
          assertEquals(1, resultSet.getInt(1), "迁移后应存在 " + table + " 表");
        }
      }
      try (ResultSet resultSet = statement.executeQuery(
          "SELECT count(*) FROM `node_bind` WHERE node_name IN ('PR审核','合并PR')")) {
        assertTrue(resultSet.next());
        assertEquals(2, resultSet.getInt(1), "迁移后应补种PR审核与合并PR节点");
      }
      try (ResultSet resultSet = statement.executeQuery(
          "SELECT count(*) FROM `pipeline_action` WHERE execute_type IN ('PR_REVIEW','PR_MERGE')")) {
        assertTrue(resultSet.next());
        assertEquals(2, resultSet.getInt(1), "迁移后应补种PR审核与合并PR执行器");
      }
      try (ResultSet resultSet = statement.executeQuery("PRAGMA user_version")) {
        assertTrue(resultSet.next());
        assertEquals(29, resultSet.getInt(1));
      }
    } finally {
      dataSource.close();
    }
  }

  @Test
  void migrateSeedsDemoDataAndRepairsDirtyRowsForLegacyDatabase() throws Exception {
    Path database = tempDir.resolve("legacy-v26-seed.db");
    HikariDataSource initial = (HikariDataSource) SqliteDataSourceFactory.create(database, true);
    try (Connection connection = initial.getConnection();
        Statement statement = connection.createStatement()) {
      // 先按照当前脚本建出完整库，再回退成 v26 旧种子的形态
      statement.execute("DELETE FROM `environment`");
      statement.execute("DELETE FROM `pipeline_template`");
      statement.execute("DELETE FROM `service_api`");
      statement.execute("DELETE FROM `test_case` WHERE `test_case_id`='c7a057031c1d493e9c4a0cb8a331e456'");
      statement.execute("DELETE FROM `resource` "
          + "WHERE `resource_id`='perm:79052a820e9acb1bf9719fe67058bafe'");
      statement.execute("DELETE FROM `role_resource` "
          + "WHERE `resource_id`='perm:79052a820e9acb1bf9719fe67058bafe'");
      statement.execute("UPDATE `pipeline` SET `stage`=NULL WHERE `pipeline_id` IN "
          + "('e9750851db224383b49a0952d8bf1245','4dd645438ba6496590be022af87e662b')");
      statement.execute("UPDATE `node_bind` SET `user_id`='admin'");
      statement.execute("INSERT OR IGNORE INTO `user_role` (`user_id`, `role_id`) VALUES "
          + "('8484171e0805487ca4afdb990c2a74d8','6f1b9ec0df86416186b8c0bf2732b8f0')");
      statement.execute("INSERT OR IGNORE INTO `resource_member` "
          + "(`id`, `resource_id`, `relation_id`, `create_time`, `member_type`) VALUES "
          + "(1873556333190492161,'c803c94b2f8f45e8a09b56168d2d14b0',"
          + "'d595a3d55b4e47978dd25cb8acb3e753',1735525613483,'service')");
      statement.execute("PRAGMA user_version = 26");
    } finally {
      initial.close();
    }

    HikariDataSource dataSource = (HikariDataSource) SqliteDataSourceFactory.create(database, true);
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      assertEquals(1, queryInt(statement,
          "SELECT count(*) FROM `environment` WHERE env_id='1d2f6a32872b42688dddb6f6cbd29b6b' "
              + "AND env_code='dev'"), "升级后应补种默认 SSH 开发环境");
      assertEquals(4, queryInt(statement, "SELECT count(*) FROM `pipeline_template`"),
          "升级后应补种标准流水线模版");
      assertEquals(2, queryInt(statement, "SELECT count(*) FROM `service_api` WHERE status=1"),
          "升级后应补种服务接口");
      assertEquals(1, queryInt(statement,
          "SELECT count(*) FROM `test_case` WHERE test_case_id='c7a057031c1d493e9c4a0cb8a331e456'"),
          "升级后应补种演示测试集");
      assertEquals(1, queryInt(statement,
          "SELECT count(*) FROM `resource` WHERE content='system:write' "
              + "AND resource_id='perm:79052a820e9acb1bf9719fe67058bafe'"),
          "升级后应补种系统配置管理权限点");
      assertEquals(2, queryInt(statement,
          "SELECT count(*) FROM `role_resource` "
              + "WHERE resource_id='perm:79052a820e9acb1bf9719fe67058bafe' "
              + "AND role_id IN ('f123e67774a97eea6b60e50c9154db09','032e2dd06ee11e101031f52471da0548')"),
          "升级后应补种平台超级管理员与运维管理员的系统配置权限点绑定");
      assertEquals(10, queryInt(statement, "SELECT count(*) FROM `role`"),
          "升级后内置岗位角色应重建为 10 个");
      assertEquals(0, queryInt(statement,
          "SELECT count(*) FROM `role_resource` WHERE role_id='fa16a5f788784e25a280fb6adadfc831'"),
          "升级后历史内置角色的资源绑定应被清理");
      assertEquals(0, queryInt(statement,
          "SELECT count(*) FROM `node_bind` WHERE user_id='admin'"), "升级后节点类型不应再指向 admin");
      assertEquals(8, queryInt(statement,
          "SELECT count(*) FROM `node_bind` WHERE user_id='d595a3d55b4e47978dd25cb8acb3e753'"),
          "升级后节点类型应归属默认管理员 windy");
      assertEquals(0, queryInt(statement,
          "SELECT count(*) FROM `user_role` WHERE user_id='8484171e0805487ca4afdb990c2a74d8'"),
          "升级后应清理悬空用户的角色绑定");
      assertEquals(0, queryInt(statement,
          "SELECT count(*) FROM `resource_member` "
              + "WHERE resource_id='c803c94b2f8f45e8a09b56168d2d14b0'"), "升级后应清理悬空的服务成员");
      assertEquals(3, queryInt(statement, "SELECT count(*) FROM `pipeline` WHERE stage='dev'"),
          "升级后演示流水线应补齐 dev 阶段");
      assertEquals(29, queryInt(statement, "PRAGMA user_version"), "升级后库版本应为 29");
    } finally {
      dataSource.close();
    }
  }

  @Test
  void migrateRebuildsBuiltinRolesAndKeepsCustomRolesForVersion28Database() throws Exception {
    Path database = tempDir.resolve("legacy-v28-role.db");
    HikariDataSource initial = (HikariDataSource) SqliteDataSourceFactory.create(database, true);
    try (Connection connection = initial.getConnection();
        Statement statement = connection.createStatement()) {
      // 回退成 v28 的旧内置角色体系：清空新种子角色，写入 7 个旧菜单包角色、旧绑定与默认组织授权
      statement.execute("DELETE FROM `role_resource`");
      statement.execute("DELETE FROM `user_role`");
      statement.execute("DELETE FROM `role`");
      statement.execute("INSERT INTO `role` (`role_id`, `role_name`, `description`, `sort`, `status`, "
          + "`create_time`, `update_time`) VALUES "
          + "('5422e309eb7545279a3378ui706112602', 'API接口权限', NULL, NULL, 1, 1, 1), "
          + "('5422e309eb7545279a33787706112601', '工作台菜单角色', NULL, NULL, 1, 1, 1), "
          + "('98322792c9f84e199b75d34ab0b4a92e', '服务管理菜单角色', NULL, NULL, 1, 1, 1), "
          + "('ea7de5d96d2e4e4992b98baef75d4238', '流水线菜单角色', NULL, NULL, 1, 1, 1), "
          + "('7ba4833884d54607b2af7267ef09984e', '测试管理菜单角色', NULL, NULL, 1, 1, 1), "
          + "('fa16a5f788784e25a280fb6adadfc831', '系统管理菜单角色', NULL, NULL, 1, 1, 1), "
          + "('6f1b9ec0df86416186b8c0bf2732b8f0', '发布审批', NULL, NULL, 1, 1, 1)");
      statement.execute("INSERT INTO `role_resource` (`resource_id`, `role_id`) VALUES "
          + "('5ec9cf42c9be42c8bf5fe80becaa0b82', '5422e309eb7545279a3378ui706112602'), "
          + "('9b8f6be42458c130ce6ecc6691305a3e', 'fa16a5f788784e25a280fb6adadfc831'), "
          + "('perm:79052a820e9acb1bf9719fe67058bafe', 'fa16a5f788784e25a280fb6adadfc831'), "
          + "('7686bfb566964a2b93b1c076f825cca6', '6f1b9ec0df86416186b8c0bf2732b8f0')");
      statement.execute("INSERT INTO `user_role` (`user_id`, `role_id`) VALUES "
          + "('6af9723bf78445b1a2c2948bc04d97c8', '5422e309eb7545279a3378ui706112602'), "
          + "('6af9723bf78445b1a2c2948bc04d97c8', 'fa16a5f788784e25a280fb6adadfc831')");
      // 用户自建角色与授权在迁移后必须保留
      statement.execute("INSERT INTO `role` (`role_id`, `role_name`, `description`, `sort`, `status`, "
          + "`create_time`, `update_time`) VALUES "
          + "('5a1f0c7d4b2e4f6a8c0d1e2f3a4b5c6d', '自定义发布角色', '团队自建', NULL, 1, 1, 1)");
      statement.execute("INSERT INTO `role_resource` (`resource_id`, `role_id`) VALUES "
          + "('5ec9cf42c9be42c8bf5fe80becaa0b81', '5a1f0c7d4b2e4f6a8c0d1e2f3a4b5c6d')");
      statement.execute("INSERT INTO `user_role` (`user_id`, `role_id`) VALUES "
          + "('f0e1d2c3b4a5968778695a4b3c2d1e0f', '5a1f0c7d4b2e4f6a8c0d1e2f3a4b5c6d')");
      statement.execute("PRAGMA user_version = 28");
    } finally {
      initial.close();
    }

    HikariDataSource dataSource = (HikariDataSource) SqliteDataSourceFactory.create(database, true);
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      assertEquals(11, queryInt(statement, "SELECT count(*) FROM `role`"),
          "升级后应保留自建角色并重建 10 个内置岗位角色");
      assertEquals(0, queryInt(statement,
          "SELECT count(*) FROM `role` WHERE role_id IN ('5422e309eb7545279a3378ui706112602', "
              + "'5422e309eb7545279a33787706112601', '98322792c9f84e199b75d34ab0b4a92e', "
              + "'ea7de5d96d2e4e4992b98baef75d4238', '7ba4833884d54607b2af7267ef09984e', "
              + "'fa16a5f788784e25a280fb6adadfc831', '6f1b9ec0df86416186b8c0bf2732b8f0')"),
          "升级后应清理 7 个历史菜单包角色");
      assertEquals(1, queryInt(statement,
          "SELECT count(*) FROM `role` WHERE role_id='5a1f0c7d4b2e4f6a8c0d1e2f3a4b5c6d'"),
          "升级后应保留用户自建角色");
      assertEquals(155, queryInt(statement,
          "SELECT count(*) FROM `role_resource` WHERE role_id <> '5a1f0c7d4b2e4f6a8c0d1e2f3a4b5c6d'"),
          "升级后内置角色应重建 155 条资源绑定");
      assertEquals(0, queryInt(statement,
          "SELECT count(*) FROM `role_resource` WHERE role_id IN ('5422e309eb7545279a3378ui706112602', "
              + "'5422e309eb7545279a33787706112601', '98322792c9f84e199b75d34ab0b4a92e', "
              + "'ea7de5d96d2e4e4992b98baef75d4238', '7ba4833884d54607b2af7267ef09984e', "
              + "'fa16a5f788784e25a280fb6adadfc831', '6f1b9ec0df86416186b8c0bf2732b8f0')"),
          "升级后应清理历史内置角色的资源绑定");
      assertEquals(1, queryInt(statement,
          "SELECT count(*) FROM `role_resource` WHERE role_id='5a1f0c7d4b2e4f6a8c0d1e2f3a4b5c6d'"),
          "升级后应保留用户自建角色的资源绑定");
      assertEquals(3, queryInt(statement, "SELECT count(*) FROM `user_role`"),
          "升级后应保留 2 条默认授权与 1 条自建角色授权");
      assertEquals(0, queryInt(statement,
          "SELECT count(*) FROM `user_role` WHERE role_id IN ('5422e309eb7545279a3378ui706112602', "
              + "'fa16a5f788784e25a280fb6adadfc831')"),
          "升级后应清理历史内置角色的用户授权");
      assertEquals(1, queryInt(statement,
          "SELECT count(*) FROM `user_role` WHERE user_id='6af9723bf78445b1a2c2948bc04d97c8' "
              + "AND role_id='02e7cf719d46d74ab38c30bb23d1b052'"),
          "默认组织应绑定基础成员角色");
      assertEquals(1, queryInt(statement,
          "SELECT count(*) FROM `user_role` WHERE user_id='d595a3d55b4e47978dd25cb8acb3e753' "
              + "AND role_id='f123e67774a97eea6b60e50c9154db09'"),
          "默认管理员应绑定平台超级管理员角色");
      assertEquals(1, queryInt(statement,
          "SELECT count(*) FROM `user_role` WHERE user_id='f0e1d2c3b4a5968778695a4b3c2d1e0f' "
              + "AND role_id='5a1f0c7d4b2e4f6a8c0d1e2f3a4b5c6d'"),
          "升级后应保留用户自建角色的用户授权");
      assertEquals(29, queryInt(statement, "PRAGMA user_version"), "升级后库版本应为 29");
    } finally {
      dataSource.close();
    }
  }

  private static boolean hasColumn(Statement statement, String table, String column)
      throws Exception {
    try (ResultSet resultSet = statement.executeQuery("PRAGMA table_info(`" + table + "`)")) {
      while (resultSet.next()) {
        if (column.equalsIgnoreCase(resultSet.getString("name"))) {
          return true;
        }
      }
    }
    return false;
  }

  private static int queryInt(Statement statement, String sql) throws Exception {
    try (ResultSet resultSet = statement.executeQuery(sql)) {
      assertTrue(resultSet.next());
      return resultSet.getInt(1);
    }
  }

  private static void assertUserSecurityColumns(Statement statement) throws Exception {
    java.util.Set<String> columns = new java.util.HashSet<>();
    try (ResultSet resultSet = statement.executeQuery("PRAGMA table_info(`user`)")) {
      while (resultSet.next()) {
        columns.add(resultSet.getString("name").toLowerCase());
      }
    }
    String[] expected = {"last_login_time", "last_login_ip", "lock_until", "password_expire_time"};
    for (String column : expected) {
      assertTrue(columns.contains(column), "迁移后 user 表应包含列 " + column);
    }
  }
}
