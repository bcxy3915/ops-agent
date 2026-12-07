package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.automation.execution.config.LocalDeployProperties;
import com.example.opsaiagent.common.error.ErrorCode;
import com.example.opsaiagent.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 验证本机部署目标白名单、备份 / 替换与校验逻辑，使用临时目录，不拉起真实进程。 */
class LocalProcessOperatorTest {

    @TempDir
    Path tempDir;

    private LocalProcessOperator operator;
    private LocalDeployProperties.Target target;

    @BeforeEach
    void setUp() {
        LocalDeployProperties properties = new LocalDeployProperties();
        properties.setArtifactsDir(tempDir.toString());
        target = new LocalDeployProperties.Target();
        target.setBaseUrl("http://127.0.0.1:18081");
        target.setWorkDir("todo-service");
        target.setJarName("app.jar");
        properties.getTargets().put("svc-todo", target);
        operator = new LocalProcessOperator(properties);
    }

    /**
     * 未登记的服务取不到目标。
     * 无入参。
     */
    @Test
    void targetRejectsUnregisteredService() {
        assertThatThrownBy(() -> operator.target("svc-unknown"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_TARGET_NOT_CONFIGURED);
    }

    /**
     * 备份当前运行 jar 到版本快照目录。
     * 无入参。
     */
    @Test
    void backupCurrentStoresSnapshot() throws Exception {
        Path jar = operator.jarPath(target);
        Files.createDirectories(operator.workDir(target));
        Files.write(jar, new byte[]{1, 2, 3});

        Path backup = operator.backupCurrent("svc-todo", target);
        assertThat(backup).isNotNull();
        assertThat(backup.getParent()).isEqualTo(operator.backupDir("svc-todo"));
        assertThat(backup.getFileName().toString()).endsWith("-app.jar");
        assertThat(Files.readAllBytes(backup)).containsExactly(1, 2, 3);
    }

    /**
     * 无运行 jar 时备份返回空，最新快照也取不到。
     * 无入参。
     */
    @Test
    void backupCurrentWithoutJarReturnsNull() {
        assertThat(operator.backupCurrent("svc-todo", target)).isNull();
        assertThat(operator.latestBackup("svc-todo", target)).isNull();
        assertThat(operator.listBackups("svc-todo", target)).isEmpty();
    }

    /**
     * 快照按时间戳排序，最新一份可定位。
     * 无入参。
     */
    @Test
    void latestBackupPicksNewest() throws Exception {
        Path dir = operator.backupDir("svc-todo");
        Files.createDirectories(dir);
        Files.write(dir.resolve("20261207090000-app.jar"), new byte[]{1});
        Files.write(dir.resolve("20261207100000-app.jar"), new byte[]{2});

        List<Path> backups = operator.listBackups("svc-todo", target);
        assertThat(backups).hasSize(2);
        assertThat(operator.latestBackup("svc-todo", target).getFileName().toString())
                .isEqualTo("20261207100000-app.jar");
    }

    /**
     * 用制品替换运行 jar，内容一致。
     * 无入参。
     */
    @Test
    void replaceJarCopiesArtifact() throws Exception {
        Path artifact = tempDir.resolve("exec-1").resolve("fix.jar");
        Files.createDirectories(artifact.getParent());
        Files.write(artifact, new byte[]{9, 8, 7});

        operator.replaceJar(target, artifact);
        assertThat(Files.readAllBytes(operator.jarPath(target))).containsExactly(9, 8, 7);
    }

    /**
     * 文件 SHA-256 与标准摘要一致。
     * 无入参。
     */
    @Test
    void sha256MatchesStandardDigest() throws Exception {
        byte[] content = "hello-jar".getBytes();
        Path file = tempDir.resolve("a.jar");
        Files.write(file, content);

        String expected = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        assertThat(operator.sha256(file)).isEqualTo(expected);
    }

    /**
     * 无 PID 文件时 stop 视为未运行，不报错。
     * 无入参。
     */
    @Test
    void stopWithoutPidFileIsNoop() {
        assertThat(operator.stop(target)).isFalse();
    }

    /**
     * 启动命令缺少 {jar} 占位符直接拒绝。
     * 无入参。
     */
    @Test
    void startRejectsCommandWithoutPlaceholder() {
        LocalDeployProperties.Target bad = new LocalDeployProperties.Target();
        bad.setBaseUrl("http://127.0.0.1:1");
        bad.setWorkDir("w");
        bad.setJarName("app.jar");
        bad.setStartCommand("java -jar app.jar");
        assertThatThrownBy(() -> operator.start(bad))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_TARGET_NOT_CONFIGURED);
    }
}
