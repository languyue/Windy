package com.zj.infrastructure.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.nio.file.Paths;

/**
 * 数据源装配：配置了 DB_HOST 连 MySQL，未配置则退化为本机 SQLite 文件库。
 *
 * <p>放在 infrastructure.config 而不是各应用自己的 config 包，是因为 console 与 master
 * 都要用同一套判定与初始化逻辑，避免两份实现漂移。两个应用的组件扫描都覆盖本包。</p>
 *
 * <p>SQLite 是单机模式：不假设 console 与 master 跨主机部署，也不支持多个 master 共享文件。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Configuration
public class WindyDataSourceConfiguration {

    private static final String MYSQL_JDBC_DRIVER = "com.mysql.cj.jdbc.Driver";

    private static final String MYSQL_JDBC_URL_FORMAT = "jdbc:mysql://%s/%s?serverTimezone=UTC&allowPublicKeyRetrieval"
        + "=true&useSSL=false&useUnicode=true&characterEncoding=utf-8";

    private static final String DATABASE_NAME = "windy";

    @Value("${DB_HOST:}")
    private String dbHost;

    @Value("${DB_USERNAME:windy}")
    private String dbUsername;

    @Value("${DB_PASSWORD:windy!123}")
    private String dbPassword;

    /**
     * SQLite 数据文件，默认与 token 密钥同目录
     */
    @Value("${windy.db.sqlite.path:${user.home}/.windy/windy.db}")
    private String sqlitePath;

    /**
     * 是否在启动时自动建表与灌种子，已有库可关闭
     */
    @Value("${windy.db.sqlite.init:true}")
    private boolean sqliteInit;

    @Bean
    public DataSource dataSource() {
        if (StringUtils.hasText(dbHost)) {
            return mysqlDataSource();
        }
        log.info("DB_HOST is empty, fallback to sqlite file database: {}", sqlitePath);
        return SqliteDataSourceFactory.create(Paths.get(sqlitePath), sqliteInit);
    }

    private DataSource mysqlDataSource() {
        String jdbcUrl = String.format(MYSQL_JDBC_URL_FORMAT, dbHost, DATABASE_NAME);
        log.info("connect mysql url={}", jdbcUrl);
        DriverManagerDataSource dataSource = new DriverManagerDataSource();
        dataSource.setDriverClassName(MYSQL_JDBC_DRIVER);
        dataSource.setUrl(jdbcUrl);
        dataSource.setUsername(dbUsername);
        dataSource.setPassword(dbPassword);
        return dataSource;
    }
}
