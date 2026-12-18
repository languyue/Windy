package com.zj.arch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
        assertEquals(14, resultSet.getInt(1));
      }
    } finally {
      dataSource.close();
    }
  }
}
