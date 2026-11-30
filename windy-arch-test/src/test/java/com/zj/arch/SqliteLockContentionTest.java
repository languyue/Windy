package com.zj.arch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.infrastructure.config.SqliteDataSourceFactory;
import com.zj.infrastructure.lock.OptimisticLockStore;
import com.zj.infrastructure.mapper.pipeline.OptimisticLockMapper;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.jdbc.support.SQLErrorCodeSQLExceptionTranslator;

/**
 * optimistic_lock 租约竞争在 SQLite 下的行为守卫。
 *
 * <p>SQLite 的唯一约束冲突不会被 Spring 翻译成 DuplicateKeyException（spring-jdbc 内置的
 * sql-error-codes.xml 没有 SQLite 条目），{@code OptimisticLockStore.create} 需要自己识别
 * UncategorizedSQLException 里的 UNIQUE constraint failed 并返回 null，否则租约竞争会变成 500。</p>
 */
class SqliteLockContentionTest {

  @TempDir
  Path tempDir;

  @Test
  void sqliteUniqueViolationFallsBackToUncategorized() throws Exception {
    DataSource dataSource = SqliteDataSourceFactory.create(tempDir.resolve("lock.db"), true);
    SQLErrorCodeSQLExceptionTranslator translator = new SQLErrorCodeSQLExceptionTranslator(dataSource);

    try (Connection connection = dataSource.getConnection()) {
      execute(connection, "INSERT INTO `optimistic_lock` VALUES "
          + "(1,'biz-dup','127.0.0.1','node-1',1,1,2)");

      SQLException duplicate = captureUniqueViolation(connection, "biz-dup");
      assertNotNull(duplicate, "biz_code 唯一约束应当阻止第二次插入");
      assertTrue(isUniqueConstraint(duplicate), "sqlite-jdbc 应返回 UNIQUE constraint 信息");
      RuntimeException translated = translator.translate("insert", null, duplicate);
      // 记录事实：Spring 5.2 内置错误码配置没有 SQLite，唯一冲突只能落到未分类异常
      assertTrue(translated instanceof UncategorizedSQLException,
          "Spring 未内置 SQLite 错误码，唯一冲突应翻译为 UncategorizedSQLException，实际为: " + translated);
      assertEquals(1, count(connection, "SELECT count(*) FROM `optimistic_lock`"));
    }
  }

  @Test
  void createReturnsNullWhenSqliteRejectsDuplicateBizCode() throws Exception {
    DataSource dataSource = SqliteDataSourceFactory.create(tempDir.resolve("lease.db"), true);
    SQLErrorCodeSQLExceptionTranslator translator = new SQLErrorCodeSQLExceptionTranslator(dataSource);

    UncategorizedSQLException conflict;
    try (Connection connection = dataSource.getConnection()) {
      execute(connection, "INSERT INTO `optimistic_lock` VALUES "
          + "(1,'biz-lease','127.0.0.1','node-1',1,1,2)");
      SQLException duplicate = captureUniqueViolation(connection, "biz-lease");
      assertNotNull(duplicate, "biz_code 唯一约束应当阻止第二次插入");
      conflict = (UncategorizedSQLException) translator.translate("insert", null, duplicate);
    }

    OptimisticLockStore store = new OptimisticLockStore(stubMapperThrowOnInsert(conflict));
    assertNull(store.create("biz-lease", "127.0.0.1", "node-2", 1, 2),
        "租约被占用时 create 必须返回 null 而不是抛出异常");
  }

  @Test
  void createPropagatesNonUniqueDatabaseFailure() {
    UncategorizedSQLException other = new UncategorizedSQLException("insert", null,
        new SQLException("disk I/O error", "SQLITE_IOERR", 10));

    OptimisticLockStore store = new OptimisticLockStore(stubMapperThrowOnInsert(other));
    assertThrows(UncategorizedSQLException.class,
        () -> store.create("biz-lease", "127.0.0.1", "node-2", 1, 2),
        "非唯一约束的数据库失败不能被当成租约竞争吞掉");
  }

  /**
   * Mapper 是接口，用动态代理模拟"插入时抛指定异常"，避免为测试引入完整容器
   */
  private static OptimisticLockMapper stubMapperThrowOnInsert(RuntimeException failure) {
    return (OptimisticLockMapper) Proxy.newProxyInstance(
        SqliteLockContentionTest.class.getClassLoader(),
        new Class<?>[]{OptimisticLockMapper.class},
        (proxy, method, args) -> {
          if ("insert".equals(method.getName())) {
            throw failure;
          }
          return null;
        });
  }

  private static SQLException captureUniqueViolation(Connection connection, String bizCode) {
    try {
      execute(connection, "INSERT INTO `optimistic_lock` VALUES "
          + "(2,'" + bizCode + "','127.0.0.1','node-1',1,1,2)");
      return null;
    } catch (SQLException e) {
      return e;
    }
  }

  private static boolean isUniqueConstraint(SQLException e) {
    String message = e.getMessage();
    return e.getErrorCode() == 19 || (message != null && message.contains("UNIQUE constraint failed"));
  }

  private static void execute(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }

  private static int count(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      try (java.sql.ResultSet resultSet = statement.executeQuery(sql)) {
        resultSet.next();
        return resultSet.getInt(1);
      }
    }
  }
}
