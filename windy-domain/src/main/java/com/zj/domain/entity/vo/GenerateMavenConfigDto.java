package com.zj.domain.entity.vo;

import lombok.Data;
import org.apache.commons.lang.StringUtils;

@Data
public class GenerateMavenConfigDto {
    /**
     * 推送的Release Maven仓库地址
     * */
    private String mavenUrl;

    /**
     * 推送的Snapshot Maven仓库地址（为空时复用Release仓库地址）
     * */
    private String snapshotUrl;

    /**
     * 推送镜像用户
     * */
    private String userName;

    /**
     * 推送用户密码
     * */
    private String password;

    public boolean checkConfig() {
        return StringUtils.isNotBlank(mavenUrl) && StringUtils.isNotBlank(userName)
            && StringUtils.isNotBlank(password);
    }

    /**
     * 实际生效的Snapshot仓库地址：未单独配置时复用Release仓库地址
     */
    public String resolveSnapshotUrl() {
        return StringUtils.isNotBlank(snapshotUrl) ? snapshotUrl : mavenUrl;
    }
}
