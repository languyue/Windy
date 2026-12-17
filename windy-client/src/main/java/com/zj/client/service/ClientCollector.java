package com.zj.client.service;

import com.alibaba.fastjson.JSON;
import com.zj.client.entity.dto.MavenConfigDto;
import com.zj.client.handler.pipeline.executer.notify.NodeStatusQueryLooper;
import com.zj.client.handler.pipeline.executer.trigger.strategy.WaitTrigger;
import com.zj.remote.monitor.collector.ClientUsageCalculator;
import com.zj.remote.monitor.collector.InstanceCollector;
import com.zj.remote.monitor.collector.PoolMetricsCollector;
import com.zj.contract.model.monitor.PhysicsCollect;
import com.zj.contract.model.monitor.ThreadPoolCollect;
import com.zj.contract.model.rpc.ClientCollectDto;
import com.zj.contract.model.service.ToolLoadResult;
import com.zj.contract.model.service.ToolVersionDto;
import com.zj.contract.support.enums.ToolType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.List;
import java.util.Objects;

/**
 * @author guyuelan
 * @since 2023/7/4
 */
@Slf4j
@Service
public class ClientCollector {

    @Value("${windy.client.version}")
    private String clientVersion;
    private final NodeStatusQueryLooper nodeStatusQueryLooper;
    private final PoolMetricsCollector poolMetricsCollector;
    private final WaitTrigger waitTrigger;

    public ClientCollector(NodeStatusQueryLooper nodeStatusQueryLooper,
            PoolMetricsCollector poolMetricsCollector, WaitTrigger waitTrigger) {
        this.nodeStatusQueryLooper = nodeStatusQueryLooper;
        this.poolMetricsCollector = poolMetricsCollector;
        this.waitTrigger = waitTrigger;
    }

    public ClientCollectDto getInstanceInfo() {
        ClientCollectDto clientCollectDto = new ClientCollectDto();
        PhysicsCollect physics = InstanceCollector.collectPhysics();
        clientCollectDto.setPhysics(physics);
        Integer waitQuerySize = nodeStatusQueryLooper.getWaitQuerySize();
        clientCollectDto.setWaitQuerySize(waitQuerySize);
        Integer waitNodeSize = waitTrigger.getWaitSize();
        clientCollectDto.setWaitNodeSize(waitNodeSize);
        clientCollectDto.setVersion(clientVersion);
        ThreadPoolCollect poolCollect = collectPoolMetrics();
        clientCollectDto.setPoolCollect(poolCollect);
        //使用率在这里算完，console 只负责展示：百分比口径一旦散到多个端就会各算各的
        clientCollectDto.setUsage(
                ClientUsageCalculator.calculate(poolCollect, waitQuerySize, waitNodeSize));
        return clientCollectDto;
    }

    /**
     * 监控数据采集失败不能把整个实例信息接口带成 500：那样 console 的监控页会连
     * cpu、内存、版本一起看不到，而池指标本来就是排障用的辅助信息
     */
    private ThreadPoolCollect collectPoolMetrics() {
        try {
            return poolMetricsCollector.collect();
        } catch (Exception e) {
            log.warn("collect thread pool metrics error", e);
            return null;
        }
    }

    public ToolLoadResult loadLocalToolVersion(ToolVersionDto toolVersionDto) {
        boolean toolExist = checkToolExist(toolVersionDto.getType(), toolVersionDto.getInstallPath());
        boolean configSetting = true;
        if (toolExist && Objects.equals(toolVersionDto.getType(), ToolType.MAVEN.getType())) {
            MavenConfigDto mavenConfig = new MavenConfigDto();
            mavenConfig.setMavenPath(toolVersionDto.getInstallPath());
            List<MavenConfigDto.RemoteRepository> repositories = JSON.parseArray(toolVersionDto.getBuildConfig(),
                    MavenConfigDto.RemoteRepository.class);
            mavenConfig.setRemoteRepositories(repositories);
            configSetting = MavenSettingHelper.configSetting(mavenConfig);
        }

        File localFile = new File(toolVersionDto.getInstallPath());
        ToolLoadResult toolLoadResult = new ToolLoadResult();
        toolLoadResult.setSuccess(localFile.exists() && localFile.isDirectory() && toolExist && configSetting);
        return toolLoadResult;
    }

    public boolean checkToolExist(String type, String installPath) {
        try {
            String command = exchangeCommand(type, installPath);
            ProcessBuilder processBuilder = new ProcessBuilder();

            // 根据操作系统选择不同的命令解释器
            if (isWindows()) {
                processBuilder.command("cmd.exe", "/c", command);
            } else {
                processBuilder.command("sh", "-c", command);
            }

            Process process = processBuilder.start();

            // 读取标准输出
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    log.info("load shell info: " + line);
                }
            }

            // 读取错误输出
            try (BufferedReader errorReader = new BufferedReader(new InputStreamReader(process.getErrorStream()))) {
                String errorLine;
                while ((errorLine = errorReader.readLine()) != null) {
                    log.error("load shell error: " + errorLine);
                }
            }

            return process.waitFor() == 0;
        } catch (Exception e) {
            log.error("get build tool ={} version error ", type, e);
        }
        return false;
    }

    private static String exchangeCommand(String type, String installPath) {
        // 统一处理路径分隔符
        String normalizedPath = installPath.replace("/", File.separator)
                .replace("\\", File.separator);

        StringBuilder command = new StringBuilder();

        if (Objects.equals(ToolType.JAVA.getType(), type)) {
            command.append(normalizedPath)
                    .append(File.separator).append("bin")
                    .append(File.separator).append("java -version");
        } else if (Objects.equals(ToolType.GO.getType(), type)) {
            command.append(normalizedPath)
                    .append(File.separator).append("bin")
                    .append(File.separator).append("go version");
        } else if (Objects.equals(ToolType.MAVEN.getType(), type)) {
            command.append(normalizedPath)
                    .append(File.separator).append("bin")
                    .append(File.separator).append("mvn -v");
        } else {
            command.append(normalizedPath);
        }

        return command.toString();
    }

    // 判断当前操作系统是否为Windows
    private static boolean isWindows() {
        return System.getProperty("os.name").toLowerCase().contains("win");
    }
}
