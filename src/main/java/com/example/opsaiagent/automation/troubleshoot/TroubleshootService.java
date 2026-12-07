package com.example.opsaiagent.automation.troubleshoot;

import com.example.opsaiagent.automation.dto.AgentTaskDetail;
import com.example.opsaiagent.automation.recommendation.RecommendationService;
import com.example.opsaiagent.automation.service.AgentTaskQueryService;
import com.example.opsaiagent.automation.service.InspectionTaskPersistence;
import com.example.opsaiagent.common.error.ErrorCode;
import com.example.opsaiagent.exception.BusinessException;
import com.example.opsaiagent.inspection.service.InspectionService;
import com.example.opsaiagent.security.util.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Objects;

/** 排障入口：创建任务 → 基线巡检 → 多专家取证 → 根因综合 → 持久化；数据库事务不跨模型调用。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TroubleshootService {
    private final InspectionService inspection;
    private final InspectionTaskPersistence persistence;
    private final TroubleshootOrchestrator orchestrator;
    private final AgentTaskQueryService queries;
    private final RecommendationService recommendations;

    /**
     * 对目标服务执行一次完整多 Agent 排障并持久化结果。
     * @param serviceId 已登记目标服务 ID
     * @return 持久化的排障任务详情
     */
    public AgentTaskDetail troubleshoot(String serviceId) {
        var target = inspection.requireVisibleService(serviceId);
        String username = SecurityUtils.getCurrentUsername();
        String tenant = SecurityUtils.getCurrentTenantId();
        if (username == null || tenant == null || target.getTenantId() == null) {
            throw new BusinessException(ErrorCode.TENANT_REQUIRED);
        }
        var task = persistence.beginTroubleshoot(target, tenant, username);
        try {
            var baseline = inspection.inspect(serviceId);
            var current = inspection.requireVisibleService(serviceId);
            if (!Objects.equals(target.getTenantId(), current.getTenantId())
                    || !Objects.equals(target.getDeptId(), current.getDeptId())) {
                throw new BusinessException(ErrorCode.AGENT_TASK_STATE_INVALID);
            }
            var report = orchestrator.run(baseline);
            persistence.completeTroubleshoot(task, baseline, report);
            try {
                recommendations.create(task, report);
            } catch (Exception recommendationFailure) {
                log.warn("建议生成失败，不影响排障结果，任务 ID：{}", task.getId());
            }
        } catch (Exception failure) {
            try {
                persistence.fail(task);
            } catch (Exception saveFailure) {
                log.warn("排障失败状态未保存，任务 ID：{}，异常类型：{}", task.getId(), saveFailure.getClass().getSimpleName());
            }
            log.warn("多 Agent 排障任务失败，任务 ID：{}，异常类型：{}", task.getId(), failure.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "排障任务失败，任务 ID：" + task.getId());
        }
        return queries.detail(task.getId());
    }
}
