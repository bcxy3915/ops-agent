package com.example.opsaiagent.runtime.core;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * 后台事件总线配置。
 *
 * memory 为单实例本地订阅表；redis 经 Pub/Sub 跨实例广播，再转发本地订阅者。
 * 信号丢失时前端轮询作为降级兜底。
 */
@Data
@Validated
@Component
@ConfigurationProperties(prefix = "ops-agent.runtime.event-bus")
public class EventBusProperties {

    /** 总线类型：memory 单实例本地；redis 跨实例 Pub/Sub 广播。 */
    private String type = "memory";
}
