package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.automation.execution.config.LocalDeployProperties;
import com.example.opsaiagent.common.error.ErrorCode;
import com.example.opsaiagent.exception.BusinessException;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 制品存储：上传 jar 落盘到本机制品目录并计算 SHA-256。
 * 文件名仅允许白名单字符，落盘路径由服务端拼接，杜绝路径穿越；
 * 目录同时作为回退版本快照来源（保留历史版本，不删除旧包）。
 */
@Service
public class ArtifactStore {

    private static final Pattern SAFE_NAME = Pattern.compile("[a-zA-Z0-9._-]{1,128}");
    private static final long MAX_SIZE = 200L * 1024 * 1024;

    private final Path artifactsRoot;

    public ArtifactStore(LocalDeployProperties properties) {
        this.artifactsRoot = Path.of(properties.getArtifactsDir()).toAbsolutePath().normalize();
    }

    /**
     * 保存上传产物到制品目录并计算校验值。
     * @param executionId 执行记录 ID（仅用于目录分组）
     * @param file 上传的 jar 文件
     * @return 落盘结果
     */
    public StoredArtifact save(String executionId, MultipartFile file) {
        String name = file.getOriginalFilename();
        if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".jar")) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "仅支持 .jar 产物");
        }
        if (!SAFE_NAME.matcher(name).matches()) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "产物文件名仅允许字母、数字、点、下划线与中划线");
        }
        if (file.getSize() <= 0 || file.getSize() > MAX_SIZE) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "产物大小需在 1B ～ 200MB 之间");
        }
        try {
            Path dir = artifactsRoot.resolve(executionId).normalize();
            if (!dir.startsWith(artifactsRoot)) {
                throw new BusinessException(ErrorCode.INVALID_PARAMETER, "制品目录不合法");
            }
            Files.createDirectories(dir);
            Path target = dir.resolve(name).normalize();
            if (!target.startsWith(dir)) {
                throw new BusinessException(ErrorCode.INVALID_PARAMETER, "产物文件名不合法");
            }
            String digest;
            // 一次性读入字节：先算摘要再写盘，避免流被摘要消费后落盘空文件。
            byte[] bytes = file.getBytes();
            digest = sha256(new ByteArrayInputStream(bytes));
            Files.write(target, bytes, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            return new StoredArtifact(name, bytes.length, digest, target);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "产物保存失败，请重试");
        }
    }

    /**
     * 按执行记录与文件名读取已保存产物。
     * @param executionId 执行记录 ID
     * @param artifactName 产物文件名
     * @return 产物路径
     */
    public Path resolve(String executionId, String artifactName) {
        if (artifactName == null || !SAFE_NAME.matcher(artifactName).matches()) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "产物文件名不合法");
        }
        Path target = artifactsRoot.resolve(executionId).resolve(artifactName).normalize();
        if (!target.startsWith(artifactsRoot) || !Files.isRegularFile(target)) {
            throw new BusinessException(ErrorCode.EXECUTION_ARTIFACT_REQUIRED, "产物不存在，请重新上传");
        }
        return target;
    }

    private String sha256(InputStream in) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) > 0) {
            digest.update(buffer, 0, read);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    /**
     * 落盘结果。
     * @param name 文件名
     * @param size 字节数
     * @param digest SHA-256
     * @param path 落盘路径
     */
    public record StoredArtifact(String name, long size, String digest, Path path) {
    }
}
