package com.zj.contract.model.pipeline;

import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import lombok.Data;

@Data
@JsonDeserialize(using = JsonDeserializer.None.class)
public class SSHParams implements EnvAccessParams {
    /**
     * 文件运行目录
     */
    private String remotePath;

    /**
     * sshIP
     */
    private String sshIp;

    /**
     * ssh端口
     */
    private Integer sshPort;

    /**
     * ssh 用户
     */
    private String user;

    /**
     * ssh密码
     */
    private String password;

    /**
     * 项目环境端口分配范围，格式如 20000-30000
     */
    private String portRange;
}
