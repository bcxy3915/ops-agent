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
 * 本机回退适配器（ROLLBACK）。
 * 从制品目录的版本快照（backups/<serviceId>/）定位历史 jar，走与本机部署相同的停进程 → 备份当前 → 替换 → 拉起 → 健康对账链路。
 * 回退后同样把“回退前的运行包”备份进快照目录，保证回退动作本身可再回退。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LocalRollbackAdapter implements ChangeAdapter {

    private final LocalProcessOperator operator;

    @Override
    public String actionType() {
        return "ROLLBACK";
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
        List<Path> backups = operator.listBackups(execution.getServiceId(), target);
        Path latest = backups.isEmpty() ? null : backups.get(backups.size() - 1);
        boolean ok = latest != null;
        List<CheckItem> checks = List.of(
                new CheckItem("部署目标", "服务已登记本机部署目标", "workDir=" + target.getWorkDir(), true),
                new CheckItem("历史快照", "版本快照目录存在可用备份",
                        latest != null ? latest.getFileName().toString() : "无历史备份", ok),
                new CheckItem("快照数量", "至少 1 份", backups.size() + " 份", true));
        return new AdapterResult(ok, ok ? "LOCAL_ROLLBACK_PRECHECK_PASSED" : "LOCAL_ROLLBACK_NO_SNAPSHOT",
                ok ? "本机回退预检通过" : "版本快照目录没有可回退的历史 jar", true, checks);
    }

    @Override
    public AdapterResult execute(ExecutionEntity execution) {
        LocalDeployProperties.Target target = operator.target(execution.getServiceId());
        List<Path> backups = operator.listBackups(execution.getServiceId(), target);
        if (backups.isEmpty()) {
            return new AdapterResult(false, "LOCAL_ROLLBACK_NO_SNAPSHOT",
                    "版本快照目录没有可回退的历史 jar", true, List.of());
        }
        // 目标快照：优先 targetVersion 指定的时间戳前缀，否则取最新一份
        String wanted = execution.getTargetVersion();
        Path snapshot = backups.get(backups.size() - 1);
        if (wanted != null && !wanted.isBlank()) {
            snapshot = backups.stream()
                    .filter(p -> p.getFileName().toString().startsWith(wanted))
                    .reduce((first, second) -> second)
                    .orElse(snapshot);
        }
        List<CheckItem> checks = new ArrayList<>();
        try {
            boolean stopped = operator.stop(target);
            checks.add(new CheckItem("停止当前进程", "按 PID 文件停止", stopped ? "已停止" : "无运行进程", true));
            Path backup = operator.backupCurrent(execution.getServiceId(), target);
            checks.add(new CheckItem("备份当前版本", "回退前快照留存",
                    backup != null ? backup.getFileName().toString() : "无运行包可备份", true));
            operator.replaceJar(target, snapshot);
            checks.add(new CheckItem("替换运行 jar", "恢复历史快照",
                    snapshot.getFileName().toString(), true));
            operator.start(target);
            checks.add(new CheckItem("拉起进程", "按配置命令启动", "已拉起", true));
        } catch (Exception e) {
            log.warn("本机回退失败: {}", e.getMessage(), e);
            return new AdapterResult(false, "LOCAL_ROLLBACK_FAILED",
                    "本机回退中断：" + e.getMessage(), true, checks);
        }
        return new AdapterResult(true, "LOCAL_ROLLBACK_DONE", "本机回退动作完成，待健康对账", true, checks);
    }

    @Override
    public AdapterResult verify(ExecutionEntity execution) {
        LocalDeployProperties.Target target = operator.target(execution.getServiceId());
        boolean healthy = operator.awaitHealthy(target);
        Path jar = operator.jarPath(target);
        boolean fileOk = Files.isRegularFile(jar);
        List<CheckItem> checks = List.of(
                new CheckItem("健康状态", "健康端点 UP", healthy ? "UP" : "DOWN（重试上限内未恢复）", healthy),
                new CheckItem("运行文件", "回退快照已就位", fileOk ? jar.getFileName().toString() : "运行 jar 不存在", fileOk));
        boolean ok = healthy && fileOk;
        return new AdapterResult(ok, ok ? "LOCAL_ROLLBACK_VERIFY_PASSED" : "LOCAL_ROLLBACK_VERIFY_FAILED",
                ok ? "本机回退对账通过" : "本机回退对账未通过", true, checks);
    }
}
