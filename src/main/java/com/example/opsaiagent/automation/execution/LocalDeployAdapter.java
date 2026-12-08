package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.automation.execution.ChangeAdapter.AdapterResult;
import com.example.opsaiagent.automation.execution.ChangeAdapter.AdapterResult.CheckItem;
import com.example.opsaiagent.automation.execution.config.LocalDeployProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 本机重新部署适配器（REDEPLOY）。
 * 链路：预检（目标登记 / 健康基线 / 磁盘空间）→ 执行（停进程 → 备份旧包 → 替换 → 拉起）→ 对账（健康端点 + 运行 jar SHA-256 与登记值比对）。
 * 目标全部来自服务端白名单配置，API 不传命令与路径。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LocalDeployAdapter implements ChangeAdapter {

    /** 部署前磁盘最小可用空间，50MB。 */
    private static final long MIN_FREE_SPACE = 50L * 1024 * 1024;

    private final LocalProcessOperator operator;
    private final ArtifactStore artifacts;

    @Override
    public String actionType() {
        return "REDEPLOY";
    }

    @Override
    public AdapterResult dryRun(ExecutionEntity execution) {
        LocalDeployProperties.Target target;
        try {
            target = operator.target(execution.getServiceId());
        } catch (Exception e) {
            return new AdapterResult(false, "TARGET_NOT_CONFIGURED",
                    "服务未配置本机部署目标，无法进入执行", false, List.of());
        }
        boolean spaceOk = operator.usableSpace(target) >= MIN_FREE_SPACE;
        List<CheckItem> checks = new ArrayList<>();
        checks.add(new CheckItem("部署目标", "服务已登记本机部署目标", "workDir=" + target.getWorkDir(), true));
        checks.add(new CheckItem("健康基线", "记录部署前健康状态",
                operator.healthy(target) ? "UP" : "DOWN / 不可达", true));
        checks.add(new CheckItem("磁盘空间", "剩余 ≥ 50MB",
                operator.usableSpace(target) / 1024 / 1024 + "MB 可用", spaceOk));
        boolean ok = spaceOk;
        return new AdapterResult(ok, ok ? "LOCAL_PRECHECK_PASSED" : "LOCAL_PRECHECK_FAILED",
                ok ? "本机部署预检通过" : "本机磁盘空间不足，预检未通过", true, checks);
    }

    @Override
    public AdapterResult execute(ExecutionEntity execution) {
        LocalDeployProperties.Target target = operator.target(execution.getServiceId());
        Path source = artifacts.resolve(execution.getId(), execution.getArtifactName());
        String digest = operator.sha256(source);
        if (!digest.equals(execution.getArtifactDigest())) {
            return new AdapterResult(false, "ARTIFACT_DIGEST_MISMATCH",
                    "产物校验值与登记值不一致，已中止变更", true, List.of());
        }
        List<CheckItem> checks = new ArrayList<>();
        try {
            boolean stopped = operator.stop(target);
            checks.add(new CheckItem("停止旧进程", "按 PID 文件停止", stopped ? "已停止" : "无运行进程", true));
            Path backup = operator.backupCurrent(execution.getServiceId(), target);
            checks.add(new CheckItem("备份旧版本", "旧包存入版本快照目录",
                    backup != null ? backup.getFileName().toString() : "无旧包可备份", true));
            operator.replaceJar(target, source);
            checks.add(new CheckItem("替换运行 jar", "产物写入工作目录", "已替换", true));
            operator.start(target);
            checks.add(new CheckItem("拉起进程", "按配置命令启动", "已拉起", true));
        } catch (Exception e) {
            log.warn("本机部署失败: {}", e.getMessage(), e);
            return new AdapterResult(false, "LOCAL_DEPLOY_FAILED",
                    "本机部署中断：" + e.getMessage(), true, checks);
        }
        return new AdapterResult(true, "LOCAL_DEPLOY_DONE", "本机部署动作完成，待健康对账", true, checks);
    }

    @Override
    public AdapterResult verify(ExecutionEntity execution) {
        LocalDeployProperties.Target target = operator.target(execution.getServiceId());
        boolean healthy = operator.awaitHealthy(target);
        Path jar = operator.jarPath(target);
        boolean fileOk = Files.isRegularFile(jar);
        String actualDigest = fileOk ? operator.sha256(jar) : null;
        boolean digestOk = fileOk && actualDigest != null
                && actualDigest.equalsIgnoreCase(execution.getArtifactDigest());
        List<CheckItem> checks = List.of(
                new CheckItem("健康状态", "健康端点 UP", healthy ? "UP" : "DOWN（重试上限内未恢复）", healthy),
                new CheckItem("运行文件", "运行 jar 与产物一致", fileOk ? jar.getFileName().toString() : "运行 jar 不存在", fileOk),
                new CheckItem("产物校验值", "运行文件 SHA-256 = 登记值", digestOk ? "一致" : "不一致", digestOk));
        boolean ok = healthy && digestOk;
        return new AdapterResult(ok, ok ? "LOCAL_VERIFY_PASSED" : "LOCAL_VERIFY_FAILED",
                ok ? "本机部署对账通过" : "本机部署对账未通过", true, checks);
    }
}
