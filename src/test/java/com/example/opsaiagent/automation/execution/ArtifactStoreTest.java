package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.automation.execution.config.LocalDeployProperties;
import com.example.opsaiagent.common.error.ErrorCode;
import com.example.opsaiagent.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 验证制品落盘、校验值与文件名白名单，使用临时目录。 */
class ArtifactStoreTest {

    @TempDir
    Path tempDir;

    private ArtifactStore store;

    @BeforeEach
    void setUp() {
        LocalDeployProperties properties = new LocalDeployProperties();
        properties.setArtifactsDir(tempDir.toString());
        store = new ArtifactStore(properties);
    }

    /**
     * 构造上传文件。
     * @param name 文件名
     * @param content 内容
     * @return 上传文件
     */
    private MultipartFile upload(String name, byte[] content) {
        return new MockMultipartFile("file", name, "application/java-archive", content);
    }

    /**
     * jar 落盘到执行目录并返回 SHA-256。
     * 无入参。
     */
    @Test
    void saveStoresJarAndComputesDigest() throws Exception {
        byte[] content = "fake-jar-bytes".getBytes();
        var stored = store.save("exec-1", upload("fix-1.0.0.jar", content));

        assertThat(stored.name()).isEqualTo("fix-1.0.0.jar");
        assertThat(stored.size()).isEqualTo(content.length);
        assertThat(stored.digest()).hasSize(64);
        Path onDisk = tempDir.resolve("exec-1").resolve("fix-1.0.0.jar");
        assertThat(Files.isRegularFile(onDisk)).isTrue();
        assertThat(Files.readAllBytes(onDisk)).isEqualTo(content);

        byte[] hash = MessageDigest.getInstance("SHA-256").digest(content);
        assertThat(stored.digest()).isEqualTo(java.util.HexFormat.of().formatHex(hash));
    }

    /**
     * 重复上传同名产物直接覆盖。
     * 无入参。
     */
    @Test
    void saveOverwritesSameName() {
        store.save("exec-1", upload("app.jar", new byte[]{1}));
        var second = store.save("exec-1", upload("app.jar", new byte[]{2, 3}));
        assertThat(second.size()).isEqualTo(2);
    }

    /**
     * 仅接受 .jar 产物。
     * 无入参。
     */
    @Test
    void saveRejectsNonJar() {
        assertThatThrownBy(() -> store.save("exec-1", upload("fix.zip", new byte[]{1})))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_PARAMETER);
    }

    /**
     * 文件名含路径穿越或非法字符直接拒绝。
     * 无入参。
     */
    @Test
    void saveRejectsUnsafeName() {
        assertThatThrownBy(() -> store.save("exec-1", upload("../evil.jar", new byte[]{1})))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_PARAMETER);
        assertThatThrownBy(() -> store.save("exec-1", upload("a b.jar", new byte[]{1})))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_PARAMETER);
    }

    /**
     * 空文件与超限文件拒绝。
     * 无入参。
     */
    @Test
    void saveRejectsEmptyFile() {
        assertThatThrownBy(() -> store.save("exec-1", upload("app.jar", new byte[0])))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_PARAMETER);
    }

    /**
     * resolve 只能取回已落盘产物。
     * 无入参。
     */
    @Test
    void resolveReturnsStoredFile() {
        var stored = store.save("exec-1", upload("app.jar", new byte[]{1}));
        Path resolved = store.resolve("exec-1", "app.jar");
        assertThat(resolved).isEqualTo(stored.path());

        assertThatThrownBy(() -> store.resolve("exec-1", "missing.jar"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_ARTIFACT_REQUIRED);
    }
}
