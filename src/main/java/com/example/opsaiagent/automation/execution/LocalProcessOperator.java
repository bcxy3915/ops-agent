package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.automation.execution.config.LocalDeployProperties;
import com.example.opsaiagent.common.error.ErrorCode;
import com.example.opsaiagent.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * 本机部署进程操作器：停止、备份、替换、拉起与健康轮询。
 * 所有目标参数来自 {@link LocalDeployProperties} 白名单配置；
 * 启动命令按空格切分直接交给 {@link ProcessBuilder}，不经过 shell，无插值注入面。
 * 运行 jar 与备份都落在制品目录内，目录即版本快照来源。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LocalProcessOperator {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    /** 替换运行 jar 时，目标文件被占用的最大重试次数。 */
    private static final int MOVE_RETRY_LIMIT = 5;

    /** 占用重试之间的退避间隔（毫秒），等待旧进程退出后文件句柄释放。 */
    private static final long MOVE_RETRY_INTERVAL_MS = 300;

    private final LocalDeployProperties properties;

    /** 制品根目录（绝对路径）。 */
    public Path artifactsRoot() {
        return Path.of(properties.getArtifactsDir()).toAbsolutePath().normalize();
    }

    /**
     * 按服务取白名单部署目标；未登记直接拒绝。
     * @param serviceId 服务 ID
     * @return 部署目标配置
     */
    public LocalDeployProperties.Target target(String serviceId) {
        LocalDeployProperties.Target target = properties.getTargets().get(serviceId);
        if (target == null) {
            throw new BusinessException(ErrorCode.EXECUTION_TARGET_NOT_CONFIGURED,
                    "服务 " + serviceId + " 未配置本机部署目标");
        }
        return target;
    }

    /** 服务工作目录。 */
    public Path workDir(LocalDeployProperties.Target target) {
        return artifactsRoot().resolve(target.getWorkDir()).normalize();
    }

    /** 运行 jar 路径。 */
    public Path jarPath(LocalDeployProperties.Target target) {
        return workDir(target).resolve(target.getJarName()).normalize();
    }

    /** PID 文件路径。 */
    private Path pidPath(LocalDeployProperties.Target target) {
        return workDir(target).resolve("app.pid");
    }

    /** 服务备份目录（版本快照）。 */
    public Path backupDir(String serviceId) {
        return artifactsRoot().resolve("backups").resolve(serviceId).normalize();
    }

    /**
     * 停止运行中的进程（按 PID 文件，跨平台 ProcessHandle）；无 PID 文件视为未运行。
     * 终止时递归清理整棵进程树：启动器（如 javapath shim）可能 fork 出真正的 JVM 子进程，
     * 只杀父进程会让子 JVM 成为孤儿继续独占运行 jar，导致后续替换文件被拒。
     * @param target 部署目标
     * @return 是否实际停止了进程
     */
    public boolean stop(LocalDeployProperties.Target target) {
        Path pidFile = pidPath(target);
        if (!Files.isRegularFile(pidFile)) {
            return false;
        }
        try {
            long pid = Long.parseLong(Files.readString(pidFile).trim());
            Optional<ProcessHandle> handle = ProcessHandle.of(pid);
            if (handle.isEmpty()) {
                Files.deleteIfExists(pidFile);
                return true;
            }
            ProcessHandle root = handle.get();
            List<ProcessHandle> descendants = terminateTree(root);
            boolean exited = waitForExit(root, 15);
            descendants.forEach(child -> waitForExit(child, 5));
            Files.deleteIfExists(pidFile);
            return exited;
        } catch (Exception e) {
            log.warn("停止进程失败: {}", e.getMessage());
            throw new BusinessException(ErrorCode.EXECUTION_STATE_INVALID, "停止旧进程失败，已中止变更");
        }
    }

    /** 递归终止根进程及其全部后代进程，先子后父，避免子进程成为孤儿；返回后代句柄以便等待退出。 */
    private List<ProcessHandle> terminateTree(ProcessHandle root) {
        List<ProcessHandle> descendants = root.descendants().toList();
        descendants.forEach(this::destroyForcibly);
        destroyForcibly(root);
        return descendants;
    }

    private void destroyForcibly(ProcessHandle handle) {
        try {
            handle.destroyForcibly();
        } catch (Exception ignored) {
            // 进程可能已退出，忽略终止失败
        }
    }

    /**
     * 备份当前运行 jar 到版本快照目录，文件名带时间戳。
     * @param serviceId 服务 ID
     * @param target 部署目标
     * @return 备份文件路径；当前无运行 jar 时返回 null
     */
    public Path backupCurrent(String serviceId, LocalDeployProperties.Target target) {
        Path jar = jarPath(target);
        if (!Files.isRegularFile(jar)) {
            return null;
        }
        try {
            Path dir = backupDir(serviceId);
            Files.createDirectories(dir);
            String stamp = LocalDateTime.now(ZoneOffset.UTC).format(STAMP);
            Path backup = dir.resolve(stamp + "-" + target.getJarName()).normalize();
            Files.copy(jar, backup, StandardCopyOption.REPLACE_EXISTING);
            return backup;
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.EXECUTION_STATE_INVALID, "备份当前版本失败，已中止变更");
        }
    }

    /**
     * 最新一次备份（按时间戳文件名排序）。
     * @param serviceId 服务 ID
     * @param target 部署目标
     * @return 备份文件路径；无备份返回 null
     */
    public Path latestBackup(String serviceId, LocalDeployProperties.Target target) {
        Path dir = backupDir(serviceId);
        if (!Files.isDirectory(dir)) {
            return null;
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith("-" + target.getJarName()))
                    .max(Comparator.comparing(p -> p.getFileName().toString()))
                    .orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * 列出服务全部备份，旧→新排序。
     * @param serviceId 服务 ID
     * @param target 部署目标
     * @return 备份列表
     */
    public List<Path> listBackups(String serviceId, LocalDeployProperties.Target target) {
        Path dir = backupDir(serviceId);
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith("-" + target.getJarName()))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    /**
     * 用来源 jar 替换运行 jar（原子：先写临时文件再移动）。
     * 旧进程刚退出时，Windows 上运行 jar 的文件句柄/锁可能尚未释放，移动目标会抛
     * {@link AccessDeniedException}；对这类占用异常做有限次退避重试，覆盖句柄释放窗口。
     * @param target 部署目标
     * @param source 来源 jar
     */
    public void replaceJar(LocalDeployProperties.Target target, Path source) {
        try {
            Path dir = workDir(target);
            Files.createDirectories(dir);
            Path tmp = dir.resolve(target.getJarName() + ".incoming").normalize();
            Files.copy(source, tmp, StandardCopyOption.REPLACE_EXISTING);
            moveWithRetry(target, tmp);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.EXECUTION_STATE_INVALID, "替换运行 jar 失败", e);
        }
    }

    /** 移动临时 jar 到运行位置；目标被占用时退避重试，其余 IO 异常直接抛出。 */
    private void moveWithRetry(LocalDeployProperties.Target target, Path tmp) throws IOException {
        AccessDeniedException last = null;
        for (int attempt = 1; attempt <= MOVE_RETRY_LIMIT; attempt++) {
            try {
                Files.move(tmp, jarPath(target), StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
                return;
            } catch (AccessDeniedException e) {
                last = e;
                if (attempt < MOVE_RETRY_LIMIT) {
                    sleepBeforeRetry();
                }
            }
        }
        throw last != null ? last : new IOException("替换运行 jar 失败");
    }

    private void sleepBeforeRetry() {
        try {
            Thread.sleep(MOVE_RETRY_INTERVAL_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.EXECUTION_STATE_INVALID, "替换运行 jar 被中断", e);
        }
    }

    /**
     * 按配置的启动命令拉起进程并写 PID 文件。
     * @param target 部署目标
     * @return 进程句柄
     */
    public Process start(LocalDeployProperties.Target target) {
        Path jar = jarPath(target).toAbsolutePath().normalize();
        String[] tokens = resolveCommand(target.getStartCommand(), jar);
        try {
            ProcessBuilder builder = new ProcessBuilder(tokens);
            builder.directory(workDir(target).toFile());
            Path log = workDir(target).resolve("deploy.log");
            builder.redirectOutput(log.toFile());
            builder.redirectErrorStream(true);
            Process process = builder.start();
            Files.writeString(pidPath(target), String.valueOf(process.pid()));
            return process;
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.EXECUTION_STATE_INVALID, "拉起进程失败");
        }
    }

    /**
     * 解析启动命令为 argv：{jar} 占位符整体替换为 jar 路径，路径含空格也保持单个参数，不做二次切分。
     * @param command 启动命令模板，须含 {jar} 占位符
     * @param jar 运行 jar 绝对路径
     * @return 进程参数数组
     */
    String[] resolveCommand(String command, Path jar) {
        if (command == null || !command.contains("{jar}")) {
            throw new BusinessException(ErrorCode.EXECUTION_TARGET_NOT_CONFIGURED, "启动命令缺少 {jar} 占位符");
        }
        String[] tokens = command.trim().split("\\s+");
        for (int i = 0; i < tokens.length; i++) {
            if (tokens[i].contains("{jar}")) {
                tokens[i] = tokens[i].replace("{jar}", jar.toString());
            }
        }
        return tokens;
    }

    /**
     * 部署后健康轮询，直到 UP 或达到重试上限。
     * @param target 部署目标
     * @return 是否健康
     */
    public boolean awaitHealthy(LocalDeployProperties.Target target) {
        for (int i = 0; i < target.getHealthRetryLimit(); i++) {
            if (healthy(target)) {
                return true;
            }
            try {
                Thread.sleep(target.getHealthRetryIntervalMs());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    /**
     * 单次健康检查。
     * @param target 部署目标
     * @return 健康端点是否可达且状态 UP
     */
    public boolean healthy(LocalDeployProperties.Target target) {
        try {
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofMillis(target.getHealthTimeoutMs()))
                    .build();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(target.getBaseUrl().replaceAll("/+$", "") + target.getHealthPath()))
                    .timeout(Duration.ofMillis(target.getHealthTimeoutMs()))
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            return response.statusCode() == 200 && response.body() != null
                    && response.body().contains("\"status\":\"UP\"");
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 文件 SHA-256。
     * @param file 目标文件
     * @return 十六进制摘要
     */
    public String sha256(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) > 0) {
                digest.update(buffer, 0, read);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new BusinessException(ErrorCode.EXECUTION_STATE_INVALID, "读取产物校验值失败");
        }
    }

    /**
     * 工作目录所在磁盘剩余空间；目录尚未创建时先创建再查询。
     * @param target 部署目标
     * @return 可用字节数
     */
    public long usableSpace(LocalDeployProperties.Target target) {
        try {
            Path dir = workDir(target);
            if (!Files.isDirectory(dir)) {
                Files.createDirectories(dir);
            }
            return Files.getFileStore(dir).getUsableSpace();
        } catch (IOException e) {
            return 0;
        }
    }

    private boolean waitForExit(ProcessHandle handle, int timeoutSeconds) {
        for (int i = 0; i < timeoutSeconds * 2; i++) {
            if (!handle.isAlive()) {
                return true;
            }
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return !handle.isAlive();
    }
}
