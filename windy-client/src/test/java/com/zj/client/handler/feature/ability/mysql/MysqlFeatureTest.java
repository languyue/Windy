package com.zj.client.handler.feature.ability.mysql;

import com.alibaba.fastjson.JSONArray;
import com.zj.plugin.loader.ExecuteDetailVo;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * MysqlFeature 的连接回收回归：每次执行都必须把连接还给服务端。
 * 泄漏时 150 次左右的断言就能打满默认的 max_connections，
 * 且 console 与 master 连的是同一个库，会一起被拖垮。
 *
 * @author guyuelan
 */
public class MysqlFeatureTest {

  private static final String CONNECT = "127.0.0.1:3306";
  private static final String DB_NAME = "mysql";
  private static final String USER = "root";
  private static final String PASSWORD = "";
  private static final String CHECK_CONNECTIONS_SQL = "SHOW GLOBAL STATUS LIKE 'Threads_connected'";

  @BeforeAll
  public static void checkMysqlAvailable() {
    boolean available;
    try (Connection connection = DriverManager.getConnection(jdbcUrl(), USER, PASSWORD)) {
      available = connection.isValid(3);
    } catch (Exception e) {
      available = false;
    }
    //没有可用的真实库时跳过，不让环境差异把构建打红
    Assumptions.assumeTrue(available, "本机没有可用的 MySQL，跳过真实连接验证");
  }

  @Test
  public void queryShouldReturnRowsAndReleaseConnection() {
    MysqlFeature feature = new MysqlFeature();
    int before = currentConnections();

    for (int i = 0; i < 20; i++) {
      ExecuteDetailVo detail = feature.executeQuery(CONNECT, DB_NAME, USER, PASSWORD, "SELECT " + i + " AS num");
      assertTrue(detail.responseStatus(), "第 " + i + " 次查询应执行成功，错误="
          + detail.getResponseDetailVo().getErrorMessage());
      JSONArray rows = (JSONArray) detail.responseBody();
      assertEquals(1, rows.size());
      assertEquals(i, rows.getJSONObject(0).getIntValue("num"));
    }

    int after = currentConnections();
    assertTrue(after - before <= 2, "20 次查询后服务端连接数不应增长，before=" + before + " after=" + after);
  }

  @Test
  public void failedQueryShouldAlsoReleaseConnection() {
    MysqlFeature feature = new MysqlFeature();
    int before = currentConnections();

    for (int i = 0; i < 10; i++) {
      ExecuteDetailVo detail =
          feature.executeQuery(CONNECT, DB_NAME, USER, PASSWORD, "SELECT * FROM windy_not_exist_table");
      assertFalse(detail.responseStatus(), "SQL 执行失败必须返回失败状态");
      assertNotNull(detail.getResponseDetailVo().getErrorMessage());
    }

    int after = currentConnections();
    assertTrue(after - before <= 2, "失败路径同样不能留下连接，before=" + before + " after=" + after);
  }

  @Test
  public void requestInfoShouldRecordRealUrlAndMaskPassword() {
    MysqlFeature feature = new MysqlFeature();

    ExecuteDetailVo detail = feature.executeQuery(CONNECT, DB_NAME, USER, PASSWORD, "SELECT 1");

    Map<String, Object> requestTips = detail.getRequestTips();
    assertEquals(jdbcUrl(), requestTips.get("url"), "url 应记录实际连接串，而不是未格式化的模板");
    assertEquals("******", requestTips.get("password"), "密码不能出现在执行详情里");
  }

  private static String jdbcUrl() {
    return "jdbc:mysql://" + CONNECT + "/" + DB_NAME;
  }

  private static int currentConnections() {
    try (Connection connection = DriverManager.getConnection(jdbcUrl(), USER, PASSWORD);
         Statement statement = connection.createStatement();
         ResultSet resultSet = statement.executeQuery(CHECK_CONNECTIONS_SQL)) {
      assertTrue(resultSet.next());
      return resultSet.getInt(2);
    } catch (Exception e) {
      throw new IllegalStateException("读取 Threads_connected 失败", e);
    }
  }
}
