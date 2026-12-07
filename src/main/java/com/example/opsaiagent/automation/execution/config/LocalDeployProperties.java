package com.example.opsaiagent.automation.execution.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 本机部署目标白名单。
 * 服务 ID → 部署参数全部由服务端配置登记；API 调用方只能选择服务与部署方式，
 * 不能传入 jar 路径、启动命令、端口或任何目标地址，命令与路径不在请求中出现。
 */
@Data
@Validated
@Component
@ConfigurationProperties(prefix = "ops-agent.execution.local")
public class LocalDeployProperties {

    /** 制品根目录：上传产物与部署备份都保存在此目录下，须与本机适配器同盘。 */
    @NotBlank
    @Size(max = 512)
    private String artifactsDir = "./data/execution-artifacts";

    /** 默认没有登记任何部署目标；未登记的服务不能进入本机执行器。 */
    @Valid
    private Map<@Pattern(regexp = "[a-zA-Z0-9_-]{1,64}") String, @Valid Target> targets = new LinkedHashMap<>();

    /** 单个服务在本机的部署参数。 */
    @Data
    public static class Target {
        /** 服务基础地址，用于部署后健康轮询；仅支持 http / https。 */
        @NotBlank
        @Pattern(regexp = "https?://[a-zA-Z0-9.:\\[\\]-]{1,253}(/.*)?",
                message = "baseUrl 仅支持 http(s) 主机地址")
        @Size(max = 512)
        private String baseUrl;

        /** 相对 artifactsDir 的工作目录名，禁止绝对路径与穿越。 */
        @NotBlank
        @Pattern(regexp = "[a-zA-Z0-9._-]{1,64}")
        private String workDir;

        /** 运行 jar 文件名（相对工作目录），例如 app.jar。 */
        @NotBlank
        @Pattern(regexp = "[a-zA-Z0-9._-]{1,128}")
        private String jarName;

        /** 应用对外健康端点路径（相对服务 baseUrl），例如 /actuator/health。 */
        @NotBlank
        @Size(max = 256)
        private String healthPath = "/actuator/health";

        /** 启动命令模板，固定占位 {jar}；不允许出现其他插值或 shell 元字符。 */
        @NotBlank
        @Size(max = 512)
        private String startCommand = "java -jar {jar}";

        /** 启动后健康检查轮询上限次数。 */
        private int healthRetryLimit = 30;

        /** 每次健康检查轮询间隔，单位毫秒。 */
        private long healthRetryIntervalMs = 2000;

        /** 健康检查单次超时，单位毫秒。 */
        private long healthTimeoutMs = 3000;
    }
}
