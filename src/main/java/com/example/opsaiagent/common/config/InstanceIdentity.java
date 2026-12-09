package com.example.opsaiagent.common.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * 本实例身份标识。
 * 多实例部署下用于在途任务归属判定：后台任务抢占时把实例标识写入执行记录的 owner_instance，
 * 超时扫描与启动兜底只处理无主或租约已过期的记录，避免误标其他实例正在执行的任务。
 * 未显式配置 ops-agent.instance.id 时，进程启动生成随机标识，重启后变化属正常。
 */
@Component
public class InstanceIdentity {

    private final String id;

    public InstanceIdentity(@Value("${ops-agent.instance.id:}") String configuredId) {
        this.id = (configuredId == null || configuredId.isBlank())
                ? UUID.randomUUID().toString().replace("-", "")
                : configuredId;
    }

    /**
     * 当前实例标识。
     *
     * @return 实例 ID，非空
     */
    public String id() {
        return id;
    }
}
