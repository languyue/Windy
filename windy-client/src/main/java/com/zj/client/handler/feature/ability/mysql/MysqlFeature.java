package com.zj.client.handler.feature.ability.mysql;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.zj.client.utils.ExceptionUtils;
import com.zj.plugin.loader.ExecuteDetailVo;
import com.zj.plugin.loader.Feature;
import com.zj.plugin.loader.FeatureDefine;
import com.zj.plugin.loader.ParamValueType;
import com.zj.plugin.loader.ParameterDefine;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Slf4j
@Data
@Component
public class MysqlFeature implements Feature {
    /**
     * 建连超时。DriverManager 默认不设上限，目标库不可达时用例线程会一直挂在 TCP 超时上
     */
    private static final int LOGIN_TIMEOUT_SECONDS = 10;
    /**
     * 单条 SQL 的最长执行时间，避免一条慢查询把用例线程长期占住
     */
    private static final int QUERY_TIMEOUT_SECONDS = 60;

    private String driver = "org.mariadb.jdbc.Driver";
    private String jdbcUrl = "jdbc:mysql://%s/%s";

    static {
        //登录超时是 DriverManager 的全局设置，整个工程只有这里用 DriverManager，不会与其他组件互相覆盖
        DriverManager.setLoginTimeout(LOGIN_TIMEOUT_SECONDS);
    }

    public ExecuteDetailVo executeQuery(String connect,String dbName,String user,String password,String executeSql){
        ExecuteDetailVo executeDetailVo = new ExecuteDetailVo();
        String jdbc = String.format(this.jdbcUrl, connect, dbName);
        try {
            //加载驱动
            Class.forName(driver);
            //连接、语句、结果集都必须显式关闭，否则每次断言都会在服务端留下一条空闲连接，直到 sql 的 wait_timeout 才回收
            try (Connection connection = DriverManager.getConnection(jdbc, user, password);
                 Statement statement = connection.createStatement()) {
                statement.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
                try (ResultSet resultSet = statement.executeQuery(executeSql)) {
                    executeDetailVo.setResBody(readResultSet(resultSet));
                }
            }
            executeDetailVo.setStatus(true);
        } catch (Exception e) {
            log.info("execute mysql query sql error={}", ExceptionUtils.getSimplifyError(e));
            executeDetailVo.setErrorMessage(ExceptionUtils.getSimplifyError(e));
            executeDetailVo.setStatus(false);
        }

        executeDetailVo.addRequestInfo("url" , jdbc);
        executeDetailVo.addRequestInfo("user" , user);
        executeDetailVo.addRequestInfo("password" , "******");
        executeDetailVo.addRequestInfo("sql" , executeSql);

        return executeDetailVo;
    }

    private JSONArray readResultSet(ResultSet resultSet) throws SQLException {
        ResultSetMetaData metaData = resultSet.getMetaData();
        JSONArray jsonArray = new JSONArray();
        while (resultSet.next()){
            JSONObject jsonObject = new JSONObject();
            for (int position = 1; position <=  metaData.getColumnCount(); position ++){
                String columnName = metaData.getColumnName(position);
                Object columnValue = resultSet.getObject(position);
                jsonObject.put(columnName, columnValue);
            }
            jsonArray.add(jsonObject);
        }
        return jsonArray;
    }

    @Override
    public List<FeatureDefine> scanFeatureDefines() {

        List<ParameterDefine> parameterDefines = new ArrayList<>();
        ParameterDefine connect = new ParameterDefine();
        connect.setParamKey("connect");
        connect.setType(ParamValueType.String.name());
        parameterDefines.add(connect);

        ParameterDefine dbName = new ParameterDefine();
        dbName.setParamKey("dbName");
        dbName.setType(ParamValueType.String.name());
        parameterDefines.add(dbName);

        ParameterDefine user = new ParameterDefine();
        user.setParamKey("user");
        user.setType(ParamValueType.String.name());
        parameterDefines.add(user);

        ParameterDefine password = new ParameterDefine();
        password.setParamKey("password");
        password.setType(ParamValueType.String.name());
        parameterDefines.add(password);

        ParameterDefine sql = new ParameterDefine();
        sql.setParamKey("sql");
        sql.setType(ParamValueType.String.name());
        parameterDefines.add(sql);

        FeatureDefine featureDefine = new FeatureDefine();
        featureDefine.setSource(MysqlFeature.class.getName());
        featureDefine.setDescription("数据库操作");
        featureDefine.setMethod("executeQuery");
        featureDefine.setName("Mysql");
        featureDefine.setParams(parameterDefines);
        return Collections.singletonList(featureDefine);
    }

}
