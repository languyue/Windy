package com.zj.arch;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SQLite 建库脚本产物守卫。
 *
 * <p>脚本由 shell/tools/gen_sqlite_schema.py 从 sql/windy.sql 生成，这里用真实的 sqlite-jdbc
 * 导入一遍，确保产物可执行、可重复执行，并且与 MySQL 版本、PO 定义保持一致。转换规则一旦
 * 被改坏（漏表、索引重名、种子数据转义错误），必须在提交前失败。</p>
 *
 * @author guyuelan
 */
public class SqliteSchemaScriptTest {

  private static final int EXPECTED_TABLES = 71;

  private static final int EXPECTED_INDEXES = 145;

  @Test
  void schemaAndSeedShouldBeImportableAndIdempotent() throws Exception {
    Path repositoryRoot = findRepositoryRoot();
    Path mysqlDump = repositoryRoot.resolve(
        "windy-console/windy-starter/src/main/resources/sql/windy.sql");
    Path schema = repositoryRoot.resolve(
        "windy-console/windy-starter/src/main/resources/sql/sqlite/windy-sqlite-schema.sql");
    Path data = repositoryRoot.resolve(
        "windy-console/windy-starter/src/main/resources/sql/sqlite/windy-sqlite-data.sql");
    assertTrue(Files.isRegularFile(schema),
        "缺少 SQLite 建表脚本，请先执行 python3 shell/tools/gen_sqlite_schema.py: " + schema);
    assertTrue(Files.isRegularFile(data),
        "缺少 SQLite 种子数据，请先执行 python3 shell/tools/gen_sqlite_schema.py: " + data);

    Set<String> mysqlTables = parseMysqlTables(readString(mysqlDump));
    Set<String> poTables = parsePoTables(
        repositoryRoot.resolve("windy-domain/src/main/java/com/zj/infrastructure/entity/po"));
    assertEquals(EXPECTED_TABLES, mysqlTables.size(), "MySQL dump 表数变化，SQLite 脚本需要同步重新生成");
    assertEquals(EXPECTED_TABLES, poTables.size(), "PO 数量与表数不一致，检查新增表是否漏了 PO 或 @TableName");

    String schemaSql = readString(schema);
    assertFalse(schemaSql.contains("ENGINE="), "建表脚本不得残留 MySQL 的 ENGINE 子句");
    assertFalse(schemaSql.contains("AUTO_INCREMENT"), "建表脚本不得残留 AUTO_INCREMENT，主键由 MyBatis-Plus 雪花生成");
    assertFalse(schemaSql.contains("COMMENT '"), "建表脚本不得残留 MySQL 的 COMMENT 子句");

    Path tempDatabase = Files.createTempFile("windy-sqlite-", ".db");
    try (Connection connection = DriverManager.getConnection(
        "jdbc:sqlite:" + tempDatabase.toAbsolutePath())) {
      // 连续执行两遍：模拟重启与两个进程各自初始化
      executeScript(connection, schema);
      executeScript(connection, data);
      executeScript(connection, schema);
      executeScript(connection, data);

      Set<String> sqliteTables = queryNames(connection,
          "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'");
      assertEquals(mysqlTables, sqliteTables, "SQLite 表集合必须与 MySQL dump 完全一致");

      Set<String> missingTables = poTables.stream().filter(table -> !sqliteTables.contains(table))
          .collect(Collectors.toCollection(TreeSet::new));
      assertTrue(missingTables.isEmpty(), "建表脚本缺少 PO 对应的表: " + missingTables);

      Set<String> indexes = queryNames(connection,
          "SELECT name FROM sqlite_master WHERE type='index' AND name NOT LIKE 'sqlite_%'");
      assertEquals(EXPECTED_INDEXES, indexes.size(), "索引数量与 MySQL dump 不一致，检查重名索引是否被覆盖");

      // 幂等：重复执行不会写重复种子
      assertEquals(1, queryLong(connection, "SELECT count(*) FROM `user`"), "种子用户被重复写入");
      assertEquals(41, queryLong(connection, "SELECT count(*) FROM `resource`"), "种子菜单被重复写入");
      assertEquals(0, queryLong(connection,
          "SELECT count(*) FROM `resource` WHERE content='/**'"), "所有接口兜底资源应已移除");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM `resource` WHERE content='m10021'"), "系统审计菜单资源缺失");
      assertEquals(2, queryLong(connection,
          "SELECT count(*) FROM `role_resource` WHERE resource_id='perm:df76e87fe9ac561770cf9d3146cb6034'"),
          "系统审计权限点应授予平台超级管理员与审计员角色");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM `resource` WHERE resource_id='perm:79052a820e9acb1bf9719fe67058bafe' "
              + "AND content='system:write' AND operate='*'"), "系统配置管理权限点资源缺失");
      assertEquals(2, queryLong(connection,
          "SELECT count(*) FROM `role_resource` WHERE resource_id='perm:79052a820e9acb1bf9719fe67058bafe' "
              + "AND role_id IN ('f123e67774a97eea6b60e50c9154db09','032e2dd06ee11e101031f52471da0548')"),
          "系统配置管理权限点应授予平台超级管理员与运维管理员角色");
      assertEquals(10, queryLong(connection, "SELECT count(*) FROM `role`"), "内置岗位角色数量不符合预期");
      assertEquals(155, queryLong(connection, "SELECT count(*) FROM `role_resource`"),
          "内置角色资源绑定数量不符合预期");
      assertEquals(41, queryLong(connection,
          "SELECT count(*) FROM `role_resource` WHERE role_id='f123e67774a97eea6b60e50c9154db09'"),
          "平台超级管理员应绑定全部菜单与接口权限点");
      assertEquals(2, queryLong(connection, "SELECT count(*) FROM `user_role`"), "种子用户角色被重复写入");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM `user_role` WHERE user_id='6af9723bf78445b1a2c2948bc04d97c8' "
              + "AND role_id='02e7cf719d46d74ab38c30bb23d1b052'"), "默认组织应绑定基础成员角色");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM `user_role` WHERE user_id='d595a3d55b4e47978dd25cb8acb3e753' "
              + "AND role_id='f123e67774a97eea6b60e50c9154db09'"), "默认管理员应绑定平台超级管理员角色");
      assertEquals(0, queryLong(connection,
          "SELECT count(*) FROM `role` WHERE role_id IN ('5422e309eb7545279a33787706112601', "
              + "'fa16a5f788784e25a280fb6adadfc831')"), "历史菜单包角色应已清理");
      assertEquals(0, queryLong(connection,
          "SELECT count(*) FROM `user_role` WHERE user_id='8484171e0805487ca4afdb990c2a74d8'"),
          "悬空用户的角色绑定应被清理");
      assertEquals(0, queryLong(connection,
          "SELECT count(*) FROM `user_role` WHERE user_id='e834c948b5474666aac1d9aa12cb3a5a'"),
          "已删除用户的角色绑定应已清理");
      assertEquals(3, queryLong(connection,
          "SELECT count(*) FROM `space` WHERE user_id='d595a3d55b4e47978dd25cb8acb3e753'"),
          "种子空间应全部归属默认管理员 windy");
      assertEquals(3, queryLong(connection, "SELECT count(*) FROM `resource_member`"),
          "种子资源成员关系数量不符合预期");
      assertEquals(0, queryLong(connection,
          "SELECT count(*) FROM `resource_member` WHERE relation_id NOT IN "
              + "(SELECT user_id FROM `user`)"), "资源成员关系不应指向不存在的用户");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM `environment` WHERE env_id='1d2f6a32872b42688dddb6f6cbd29b6b' "
              + "AND env_code='dev' AND env_type=1 AND env_status=2"), "默认 SSH 开发环境缺失");
      assertEquals(4, queryLong(connection,
          "SELECT count(DISTINCT stage) FROM `pipeline_template` "
              + "WHERE stage IN ('dev','pr','staging','prod')"), "标准流水线模版应覆盖开发/PR/预发/生产四个阶段");
      assertEquals(3, queryLong(connection,
          "SELECT count(*) FROM `pipeline` WHERE stage='dev'"), "演示流水线应补齐阶段");
      assertEquals(2, queryLong(connection,
          "SELECT count(*) FROM `pipeline` WHERE pipeline_id IN "
              + "('e9750851db224383b49a0952d8bf1245','4dd645438ba6496590be022af87e662b') "
              + "AND service_id='db1734070f864206821a8b0ce3b6ccfe'"),
          "演示流水线应归属当前演示服务 windy-demo");
      assertEquals(0, queryLong(connection,
          "SELECT count(*) FROM `pipeline_node` WHERE config LIKE '%50ec1db3137d43b49fc7a1f3b447475f%' "
              + "OR config LIKE '%65f8105fa5184f0e9c4185cf0e5e3c1c%'"),
          "流水线节点不应残留已删除环境/任务的引用");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM `microservice` WHERE service_name='windy-demo' "
              + "AND config NOT LIKE '%github_pat%'"), "演示服务配置不应残留明文访问令牌");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM `test_case_config` WHERE param_value='http://localhost:10001'"),
          "测试集变量 host 应指向 windy-client 默认端口");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM `task_info` WHERE task_config LIKE '%http://localhost:10001%'"),
          "测试任务 host 应指向 windy-client 默认端口");
      assertEquals(2, queryLong(connection, "SELECT count(*) FROM `service_api` WHERE status=1"),
          "服务接口默认应为启用状态");

      String seedPassword = queryString(connection,
          "SELECT password FROM `user` WHERE user_name='windy'");
      assertTrue(seedPassword.startsWith("$2a$"),
          "默认账号 windy 的密码必须是 BCrypt 摘要，不能落库明文");
      assertEquals(1, queryLong(connection,
          "SELECT password_reset_required FROM `user` WHERE user_name='windy'"),
          "默认账号应处于初始化改密状态");
      assertEquals(0, queryLong(connection,
          "SELECT count(*) FROM `user` WHERE last_login_time IS NOT NULL OR last_login_ip IS NOT NULL"),
          "默认账号不应残留登录记录");
      assertEquals(2, queryLong(connection,
          "SELECT count(*) FROM `api_token` WHERE user_id='d595a3d55b4e47978dd25cb8acb3e753' "
              + "AND status=1"), "种子只应保留默认管理员正在使用的令牌");
      String[] clearedTables = {"bug", "comment", "demand", "dispatch_log", "optimistic_lock",
          "password_reset_request", "sub_dispatch_log"};
      for (String table : clearedTables) {
        assertEquals(0, queryLong(connection, "SELECT count(*) FROM `" + table + "`"),
            table + " 属于已清理的业务或运行态数据，种子不应残留");
      }

      assertEquals("BLOB", queryString(connection,
          "SELECT type FROM pragma_table_info('plugin_info') WHERE name='file_data'"),
          "插件文件列必须是 BLOB");
      assertEquals(0, queryLong(connection,
          "SELECT count(*) FROM pragma_table_info('feature_info') WHERE name='test_step'"),
          "feature_info 不应再包含已移除的 test_step 列");
      assertEquals(4, queryLong(connection,
          "SELECT count(*) FROM pragma_table_info('user') WHERE name IN "
              + "('last_login_time','last_login_ip','lock_until','password_expire_time')"),
          "user 表应包含账户安全扩展列");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM sqlite_master WHERE type='table' AND name='password_reset_request'"),
          "缺少 password_reset_request 表");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM pragma_table_info('pipeline_history') WHERE name='stage_snapshot'"),
          "pipeline_history 应包含执行阶段快照列");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM pragma_table_info('service_generate') WHERE name='description'"),
          "service_generate 应包含版本描述列");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM pragma_table_info('pipeline_node') WHERE name='parallel'"),
          "pipeline_node 应包含并行执行列");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM pragma_table_info('pipeline_history') WHERE name='pr_id'"),
          "pipeline_history 应包含关联PR列");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM pragma_table_info('pipeline_action') WHERE name='method'"),
          "pipeline_action 应包含HTTP请求方式列");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM pragma_table_info('pipeline_action') WHERE name='script'"),
          "pipeline_action 应包含执行脚本列");
      assertEquals(2, queryLong(connection,
          "SELECT count(*) FROM pragma_table_info('pipeline_action') WHERE name IN "
              + "('definition','definition_version')"),
          "pipeline_action 应包含 v2 定义列与版本列");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM sqlite_master WHERE type='table' AND name='pipeline_action_env'"),
          "缺少 pipeline_action_env 表");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM sqlite_master WHERE type='table' AND name='pipeline_action_env_var'"),
          "缺少 pipeline_action_env_var 表");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM sqlite_master WHERE type='table' AND name='pipeline_pr'"),
          "缺少 pipeline_pr 表");
      assertEquals(1, queryLong(connection,
          "SELECT count(*) FROM sqlite_master WHERE type='table' AND name='webhook_delivery'"),
          "缺少 webhook_delivery 表");
      assertEquals(8, queryLong(connection, "SELECT count(*) FROM `node_bind`"), "种子节点类型数量不符合预期");
      assertEquals(8, queryLong(connection,
          "SELECT count(*) FROM `node_bind` WHERE user_id='d595a3d55b4e47978dd25cb8acb3e753'"),
          "节点类型应归属默认管理员 windy");
      assertEquals(10, queryLong(connection, "SELECT count(*) FROM `pipeline_action`"), "种子节点执行器数量不符合预期");
    } finally {
      deleteQuietly(tempDatabase);
      deleteQuietly(Paths.get(tempDatabase + "-wal"));
      deleteQuietly(Paths.get(tempDatabase + "-shm"));
      deleteQuietly(Paths.get(tempDatabase + "-journal"));
    }
  }

  private static void executeScript(Connection connection, Path script) throws SQLException {
    ScriptUtils.executeSqlScript(connection, new FileSystemResource(script));
  }

  private static Set<String> queryNames(Connection connection, String sql) throws SQLException {
    Set<String> names = new LinkedHashSet<>();
    try (Statement statement = connection.createStatement();
         ResultSet resultSet = statement.executeQuery(sql)) {
      while (resultSet.next()) {
        names.add(resultSet.getString(1));
      }
    }
    return names;
  }

  private static long queryLong(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement();
         ResultSet resultSet = statement.executeQuery(sql)) {
      resultSet.next();
      return resultSet.getLong(1);
    }
  }

  private static String queryString(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement();
         ResultSet resultSet = statement.executeQuery(sql)) {
      resultSet.next();
      return resultSet.getString(1);
    }
  }

  private static Set<String> parseMysqlTables(String dump) {
    Matcher matcher = Pattern.compile("CREATE TABLE\\s+`([^`]+)`").matcher(dump);
    Set<String> tables = new LinkedHashSet<>();
    while (matcher.find()) {
      tables.add(matcher.group(1));
    }
    return tables;
  }

  /**
   * PO 的表名：优先取 @TableName，缺省按类名转下划线，与 MyBatis-Plus 默认策略一致
   */
  private static Set<String> parsePoTables(Path poDirectory) throws Exception {
    Set<String> tables = new LinkedHashSet<>();
    try (Stream<Path> files = Files.list(poDirectory)) {
      for (Path domainDirectory : files.filter(Files::isDirectory).collect(Collectors.toList())) {
        try (Stream<Path> poFiles = Files.list(domainDirectory)) {
          for (Path poFile : poFiles.filter(path -> path.toString().endsWith(".java"))
              .collect(Collectors.toList())) {
            String source = readString(poFile);
            Matcher matcher = Pattern.compile("@TableName\\(\"([^\"]+)\"\\)").matcher(source);
            if (matcher.find()) {
              tables.add(matcher.group(1));
              continue;
            }
            String fileName = poFile.getFileName().toString();
            String className = fileName.substring(0, fileName.length() - ".java".length());
            tables.add(className.replaceAll("(?<!^)(?=[A-Z])", "_").toLowerCase());
          }
        }
      }
    }
    return tables;
  }

  private static String readString(Path path) throws Exception {
    return new String(Files.readAllBytes(path), java.nio.charset.StandardCharsets.UTF_8);
  }

  private static void deleteQuietly(Path path) {
    try {
      Files.deleteIfExists(path);
    } catch (Exception ignored) {
      // 临时文件清理失败不影响断言结果
    }
  }

  private static Path findRepositoryRoot() {
    Path current = Paths.get("").toAbsolutePath();
    for (int i = 0; i < 5 && current != null; i++) {
      if (Files.isRegularFile(current.resolve("pom.xml"))
          && Files.isDirectory(current.resolve("windy-domain"))) {
        return current;
      }
      current = current.getParent();
    }
    throw new IllegalStateException("找不到仓库根目录，请从 windy-arch-test 模块目录执行测试");
  }
}
