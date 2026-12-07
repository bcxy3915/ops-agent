package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.automation.execution.config.LocalDeployProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** 验证回退适配器快照选择与失败短路，不拉起真实进程。 */
class LocalRollbackAdapterTest {

    @TempDir
    Path tempDir;

    private LocalProcessOperator operator;
    private LocalDeployProperties.Target target;
    private ExecutionEntity execution;

    @BeforeEach
    void setUp() {
        LocalDeployProperties properties = new LocalDeployProperties();
        properties.setArtifactsDir(tempDir.toString());
        target = new LocalDeployProperties.Target();
        target.setBaseUrl("http://127.0.0.1:18081");
        target.setWorkDir("todo-service");
        target.setJarName("app.jar");
        properties.getTargets().put("svc-todo", target);
        operator = Mockito.spy(new LocalProcessOperator(properties));

        execution = new ExecutionEntity();
        execution.setId("exec-1");
        execution.setTenantId("t1");
        execution.setServiceId("svc-todo");
        execution.setActionType("ROLLBACK");
    }

    /**
     * 无历史快照时预检失败且执行拒绝。
     * 无入参。
     */
    @Test
    void dryRunFailsWithoutSnapshot() {
        var precheck = new LocalRollbackAdapter(operator).dryRun(execution);
        assertThat(precheck.success()).isFalse();
        assertThat(precheck.code()).isEqualTo("LOCAL_ROLLBACK_NO_SNAPSHOT");
    }

    /**
     * 有快照时预检通过，执行恢复最新快照并拉起。
     * 无入参。
     */
    @Test
    void executeRestoresLatestSnapshot() throws Exception {
        Path dir = operator.backupDir("svc-todo");
        Files.createDirectories(dir);
        Files.write(dir.resolve("20261207090000-app.jar"), new byte[]{1});
        Files.write(dir.resolve("20261207100000-app.jar"), new byte[]{2});
        doReturn(false).when(operator).stop(any());
        doReturn(null).when(operator).backupCurrent(any(), any());
        doNothing().when(operator).replaceJar(any(), any());
        doReturn(null).when(operator).start(target);
        doReturn(true).when(operator).awaitHealthy(any());

        LocalRollbackAdapter adapter = new LocalRollbackAdapter(operator);
        assertThat(adapter.dryRun(execution).success()).isTrue();
        var deployed = adapter.execute(execution);
        assertThat(deployed.success()).isTrue();
        verify(operator).replaceJar(target,
                dir.resolve("20261207100000-app.jar"));
        verify(operator).start(target);

        // 预置运行 jar，供对账读取
        Files.createDirectories(operator.jarPath(target).getParent());
        Files.write(operator.jarPath(target), new byte[]{2});
        var verified = adapter.verify(execution);
        assertThat(verified.success()).isTrue();
    }

    /**
     * targetVersion 指定时间戳前缀时优先匹配该快照。
     * 无入参。
     */
    @Test
    void executePrefersTargetVersionSnapshot() throws Exception {
        Path dir = operator.backupDir("svc-todo");
        Files.createDirectories(dir);
        Files.write(dir.resolve("20261207090000-app.jar"), new byte[]{1});
        Files.write(dir.resolve("20261207100000-app.jar"), new byte[]{2});
        execution.setTargetVersion("2026120709");
        doReturn(false).when(operator).stop(any());
        doReturn(null).when(operator).backupCurrent(any(), any());
        doNothing().when(operator).replaceJar(any(), any());
        doReturn(null).when(operator).start(any());

        new LocalRollbackAdapter(operator).execute(execution);
        verify(operator).replaceJar(target,
                dir.resolve("20261207090000-app.jar"));
    }

    /**
     * 未登记部署目标时预检失败。
     * 无入参。
     */
    @Test
    void dryRunFailsWithoutTarget() {
        execution.setServiceId("svc-unknown");
        var precheck = new LocalRollbackAdapter(operator).dryRun(execution);
        assertThat(precheck.success()).isFalse();
        assertThat(precheck.code()).isEqualTo("TARGET_NOT_CONFIGURED");
    }

    /**
     * 停进程抛错时执行失败，不进入替换。
     * 无入参。
     */
    @Test
    void executeShortCircuitsOnStopFailure() throws Exception {
        Path dir = operator.backupDir("svc-todo");
        Files.createDirectories(dir);
        Files.write(dir.resolve("20261207100000-app.jar"), new byte[]{2});
        Mockito.doThrow(new RuntimeException("stop failed"))
                .when(operator).stop(any());

        var deployed = new LocalRollbackAdapter(operator).execute(execution);
        assertThat(deployed.success()).isFalse();
        assertThat(deployed.code()).isEqualTo("LOCAL_ROLLBACK_FAILED");
        verify(operator, never()).replaceJar(any(), any());
        verify(operator, never()).start(any());
    }

    /**
     * 快照列表工具方法排序正确（旧→新）。
     * 无入参。
     */
    @Test
    void listBackupsSortedOldestFirst() throws Exception {
        Path dir = operator.backupDir("svc-todo");
        Files.createDirectories(dir);
        Files.write(dir.resolve("20261207120000-app.jar"), new byte[]{1});
        Files.write(dir.resolve("20261207080000-app.jar"), new byte[]{2});
        List<Path> backups = operator.listBackups("svc-todo", target);
        assertThat(backups).extracting(p -> p.getFileName().toString())
                .containsExactly("20261207080000-app.jar", "20261207120000-app.jar");
    }
}
