package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.automation.execution.config.LocalDeployProperties;
import com.example.opsaiagent.common.error.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** 验证本机部署适配器产物校验、部署链路顺序与真实对账，不拉起真实进程。 */
class LocalDeployAdapterTest {

    /** 让 spy 的部署副作用方法不产生真实文件 / 进程。 */
    private static void doNothingOn(LocalProcessOperator spy, String method) {
        switch (method) {
            case "replaceJar" -> doNothing().when(spy).replaceJar(any(), any());
            case "start" -> doReturn(null).when(spy).start(any());
            default -> throw new IllegalArgumentException(method);
        }
    }

    @TempDir
    Path tempDir;

    private LocalProcessOperator operator;
    private ArtifactStore artifacts;
    private LocalDeployProperties.Target target;
    private ExecutionEntity execution;
    private String digest;

    @BeforeEach
    void setUp() throws Exception {
        LocalDeployProperties properties = new LocalDeployProperties();
        properties.setArtifactsDir(tempDir.toString());
        target = new LocalDeployProperties.Target();
        target.setBaseUrl("http://127.0.0.1:18081");
        target.setWorkDir("todo-service");
        target.setJarName("app.jar");
        properties.getTargets().put("svc-todo", target);
        operator = Mockito.spy(new LocalProcessOperator(properties));
        artifacts = new ArtifactStore(properties);

        byte[] content = "new-build".getBytes();
        digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        Path artifact = tempDir.resolve("exec-1").resolve("fix.jar");
        Files.createDirectories(artifact.getParent());
        Files.write(artifact, content);

        execution = new ExecutionEntity();
        execution.setId("exec-1");
        execution.setTenantId("t1");
        execution.setServiceId("svc-todo");
        execution.setActionType("REDEPLOY");
        execution.setArtifactName("fix.jar");
        execution.setArtifactDigest(digest);
    }

    /**
     * 未登记目标时预检失败。
     * 无入参。
     */
    @Test
    void dryRunFailsWithoutTarget() {
        execution.setServiceId("svc-unknown");
        var precheck = new LocalDeployAdapter(operator, artifacts).dryRun(execution);
        assertThat(precheck.success()).isFalse();
        assertThat(precheck.code()).isEqualTo("TARGET_NOT_CONFIGURED");
    }

    /**
     * 产物校验值不一致时拒绝变更。
     * 无入参。
     */
    @Test
    void executeRejectsDigestMismatch() {
        execution.setArtifactDigest("deadbeef");
        var deployed = new LocalDeployAdapter(operator, artifacts).execute(execution);
        assertThat(deployed.success()).isFalse();
        assertThat(deployed.code()).isEqualTo("ARTIFACT_DIGEST_MISMATCH");
        verify(operator, never()).stop(any());
        verify(operator, never()).start(any());
    }

    /**
     * 完整链路：停进程 → 备份 → 替换 → 拉起，对账通过。
     * 无入参。
     */
    @Test
    void executeAndVerifyHappyPath() throws Exception {
        doReturn(true).when(operator).stop(any());
        doReturn(tempDir.resolve("backup.jar")).when(operator).backupCurrent(any(), any());
        doNothingOn(operator, "replaceJar");
        doNothingOn(operator, "start");
        doReturn(true).when(operator).awaitHealthy(any());
        // 预置运行 jar 与产物一致，供对账读取
        Files.createDirectories(operator.jarPath(target).getParent());
        Files.write(operator.jarPath(target), "new-build".getBytes());

        LocalDeployAdapter adapter = new LocalDeployAdapter(operator, artifacts);
        var deployed = adapter.execute(execution);
        assertThat(deployed.success()).isTrue();
        verify(operator).stop(target);
        verify(operator).start(target);

        var verified = adapter.verify(execution);
        assertThat(verified.success()).isTrue();
        assertThat(verified.code()).isEqualTo("LOCAL_VERIFY_PASSED");
    }

    /**
     * 对账阶段健康未恢复时失败。
     * 无入参。
     */
    @Test
    void verifyFailsWhenUnhealthy() throws Exception {
        doReturn(false).when(operator).awaitHealthy(any());
        var verified = new LocalDeployAdapter(operator, artifacts).verify(execution);
        assertThat(verified.success()).isFalse();
        assertThat(verified.code()).isEqualTo("LOCAL_VERIFY_FAILED");
    }

    /**
     * 停进程抛错时部署失败且不进入替换。
     * 无入参。
     */
    @Test
    void executeShortCircuitsOnStopFailure() throws Exception {
        Mockito.doThrow(new RuntimeException("stop failed")).when(operator).stop(any());
        var deployed = new LocalDeployAdapter(operator, artifacts).execute(execution);
        assertThat(deployed.success()).isFalse();
        assertThat(deployed.code()).isEqualTo("LOCAL_DEPLOY_FAILED");
        verify(operator, never()).replaceJar(any(), any());
        verify(operator, never()).start(any());
    }

    /**
     * 产物文件丢失时执行失败。
     * 无入参。
     */
    @Test
    void executeFailsWhenArtifactMissing() {
        assertThatThrownBy(() -> artifacts.resolve("exec-1", "missing.jar"))
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_ARTIFACT_REQUIRED);
    }
}
