package com.example.opsaiagent.inspection.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** SQL 日志分析的确定性阈值，人工配置，不允许请求或模型指定。 */
@Data
@Component
@ConfigurationProperties(prefix = "ops-agent.inspection.sql")
public class SqlAnalysisProperties {
    /** 判定为慢 SQL 的最大耗时阈值，毫秒。 */
    private long slowThresholdMs = 1000;
    /** 单服务聚合返回的 SQL 指纹上限。 */
    private int maxStatements = 20;
    /** SQL 样例保留长度。 */
    private int sampleChars = 300;
}
