package com.example.opsaiagent.automation.service;

import com.example.opsaiagent.automation.diagnosis.AutonomousDiagnosisReport;
import com.example.opsaiagent.automation.diagnosis.DiagnosisLoop;
import com.example.opsaiagent.automation.entity.AgentTaskEntity;
import com.example.opsaiagent.automation.recommendation.RecommendationService;
import com.example.opsaiagent.automation.troubleshoot.TroubleshootOrchestrator;
import com.example.opsaiagent.automation.troubleshoot.TroubleshootReport;
import com.example.opsaiagent.inspection.dto.InspectionReport;
import com.example.opsaiagent.inspection.service.InspectionService;
import com.example.opsaiagent.runtime.core.CancellationHandle;
import com.example.opsaiagent.runtime.core.TaskEventBus;
import com.example.opsaiagent.runtime.core.TaskLeaseRenewal;
import com.fasterxml.jackson.core.JsonProcessingException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;

/**
 * 诊断 / 排障 / 巡检任务的后台执行编排。
 *
 * 提交后由通用后台线程池调度，HTTP 线程不等待编排完成；上下文由线程池装饰器在提交时捕获、
 * 后台恢复。编排与模型调用在数据库事务外执行，结果交持久化服务短事务落库；失败兜底标 FAILED，
 * 终态经事件总线推送前端，轮询作为降级兜底。
 */
@Slf4j
@Service
public class AgentTaskBackgroundRunner {

    private final InspectionService inspection;
    private final InspectionTaskPersistence persistence;
    private final TroubleshootOrchestrator troubleshootOrchestrator;
    private final DiagnosisLoop diagnosisLoop;
    private final RecommendationService recommendations;
    private final TaskEventBus eventBus;
    private final Executor taskExecutor;

    /**
     * 创建后台任务执行器，编排复用通用任务线程池。
     *
     * @param inspection 巡检服务
     * @param persistence 任务持久化
     * @param troubleshootOrchestrator 排障编排器
     * @param diagnosisLoop 诊断循环
     * @param recommendations 建议服务
     * @param eventBus 任务事件总线
     * @param taskExecutor 通用任务线程池
     */
    public AgentTaskBackgroundRunner(InspectionService inspection,
                                     InspectionTaskPersistence persistence,
                                     TroubleshootOrchestrator troubleshootOrchestrator,
                                     DiagnosisLoop diagnosisLoop,
                                     RecommendationService recommendations,
                                     TaskEventBus eventBus,
                                     @Qualifier("taskExecutor") Executor taskExecutor) {
        this.inspection = inspection;
        this.persistence = persistence;
        this.troubleshootOrchestrator = troubleshootOrchestrator;
        this.diagnosisLoop = diagnosisLoop;
        this.recommendations = recommendations;
        this.eventBus = eventBus;
        this.taskExecutor = taskExecutor;
    }

    /**
     * 提交任务到后台线程池执行；提交成功只代表交接成功，不代表处理完成。
     *
     * @param task 已落库的任务记录
     */
    public void submit(AgentTaskEntity task) {
        taskExecutor.execute(() -> run(task));
    }

    /**
     * 后台执行任务：重新加载记录做身份与状态校验，按任务类型跑编排并落库。
     *
     * @param task 任务记录
     */
    private void run(AgentTaskEntity task) {
        AgentTaskEntity current = persistence.reload(task.getId(), task.getTenantId());
        if (current == null || !task.getExecutionToken().equals(current.getExecutionToken())) {
            log.warn("后台任务：记录 {} 令牌已变更或不存在，跳过", task.getId());
            return;
        }
        if (!"RUNNING".equals(current.getStatus())) {
            log.warn("后台任务：记录 {} 状态为 {}，非执行中，跳过", task.getId(), current.getStatus());
            return;
        }
        if (Boolean.TRUE.equals(current.getCancelRequested())) {
            log.info("后台任务：记录 {} 已收到取消请求，在动作前协同停止", task.getId());
            persistence.finalizeCanceled(current);
            publishAndComplete(current.getId());
            return;
        }
        persistence.renewLease(current);
        TaskLeaseRenewal renewal = () -> persistence.renewLease(current) > 0;
        CancellationHandle handle = () -> cancelRequested(current);
        try {
            switch (current.getTaskType() == null ? "" : current.getTaskType()) {
                case "TROUBLESHOOT" -> runTroubleshoot(current, renewal, handle);
                case "DIAGNOSIS" -> runDiagnosis(current, renewal, handle);
                default -> runInspection(current);
            }
        } catch (Exception failure) {
            try {
                persistence.fail(current);
            } catch (Exception saveFailure) {
                log.warn("任务失败状态未保存，任务 ID：{}，异常类型：{}", current.getId(),
                        saveFailure.getClass().getSimpleName());
            }
            log.warn("后台任务执行失败，任务 ID：{}，异常类型：{}", current.getId(), failure.getClass().getSimpleName());
        } finally {
            publishAndComplete(current.getId());
        }
    }

    /** 发布终态信号并关闭订阅流。 */
    private void publishAndComplete(String taskId) {
        eventBus.publish(taskId);
        eventBus.complete(taskId);
    }

    /**
     * 重读库判断是否已被请求取消；编排长调用前复查，避免对已取消任务继续取证。
     *
     * @param task 后台执行中的任务
     * @return 已请求取消为 true
     */
    private boolean cancelRequested(AgentTaskEntity task) {
        AgentTaskEntity latest = persistence.reload(task.getId(), task.getTenantId());
        return latest != null && Boolean.TRUE.equals(latest.getCancelRequested());
    }

    /**
     * 后台执行只读巡检并落库。
     *
     * @param task 任务记录
     */
    private void runInspection(AgentTaskEntity task) throws JsonProcessingException {
        InspectionReport report = inspection.inspect(task.getServiceId());
        verifyScope(task);
        if (cancelRequested(task)) {
            persistence.finalizeCanceled(task);
            return;
        }
        persistence.complete(task, report);
    }

    /**
     * 后台执行多专家并行取证与根因综合，落库后生成建议。
     *
     * @param task 任务记录
     * @param renewal 租约续期回调
     * @param handle 取消句柄，编排间隙复查
     */
    private void runTroubleshoot(AgentTaskEntity task, TaskLeaseRenewal renewal, CancellationHandle handle)
            throws JsonProcessingException {
        InspectionReport baseline = inspection.inspect(task.getServiceId());
        verifyScope(task);
        if (cancelRequested(task)) {
            persistence.finalizeCanceled(task);
            return;
        }
        List<PriorEvidence> prior = persistence.listPriorEvidence(task.getTenantId(), task.getServiceId(), 5);
        TroubleshootReport report = troubleshootOrchestrator.run(baseline, renewal, prior, handle);
        if (handle.isCancelRequested()) {
            persistence.finalizeCanceled(task);
            return;
        }
        persistence.completeTroubleshoot(task, baseline, report);
        try {
            recommendations.create(task, report);
        } catch (Exception recommendationFailure) {
            log.warn("建议生成失败，不影响排障结果，任务 ID：{}", task.getId());
        }
    }

    /**
     * 后台执行有界自主诊断并落库。
     *
     * @param task 任务记录
     * @param renewal 租约续期回调
     * @param handle 取消句柄，编排间隙复查
     */
    private void runDiagnosis(AgentTaskEntity task, TaskLeaseRenewal renewal, CancellationHandle handle)
            throws JsonProcessingException {
        InspectionReport baseline = inspection.inspect(task.getServiceId());
        verifyScope(task);
        if (cancelRequested(task)) {
            persistence.finalizeCanceled(task);
            return;
        }
        List<PriorEvidence> prior = persistence.listPriorEvidence(task.getTenantId(), task.getServiceId(), 5);
        AutonomousDiagnosisReport result = diagnosisLoop.run(baseline, renewal, prior, handle);
        if (handle.isCancelRequested()) {
            persistence.finalizeCanceled(task);
            return;
        }
        persistence.completeDiagnosis(task, baseline, result);
    }

    /**
     * 复核目标服务归属未在执行期间漂移。
     *
     * @param task 任务记录
     */
    private void verifyScope(AgentTaskEntity task) {
        var current = inspection.requireVisibleService(task.getServiceId());
        if (!Objects.equals(task.getTenantId(), current.getTenantId())
                || !Objects.equals(task.getDeptId(), current.getDeptId())) {
            throw new IllegalStateException("任务目标归属已变更");
        }
    }
}
