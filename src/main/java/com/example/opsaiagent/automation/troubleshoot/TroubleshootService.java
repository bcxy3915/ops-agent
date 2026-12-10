package com.example.opsaiagent.automation.troubleshoot;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.opsaiagent.automation.dto.AgentTaskDetail;
import com.example.opsaiagent.automation.service.AgentTaskBackgroundRunner;
import com.example.opsaiagent.automation.service.AgentTaskQueryService;
import com.example.opsaiagent.automation.service.InspectionTaskPersistence;
import com.example.opsaiagent.common.error.ErrorCode;
import com.example.opsaiagent.exception.BusinessException;
import com.example.opsaiagent.inspection.service.InspectionService;
import com.example.opsaiagent.ops.entity.OpsServiceEntity;
import com.example.opsaiagent.ops.mapper.OpsServiceMapper;
import com.example.opsaiagent.security.util.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/** 排障入口：创建任务并移交后台编排；数据库事务不跨模型与工具调用。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TroubleshootService {
    private final InspectionService inspection;
    private final InspectionTaskPersistence persistence;
    private final AgentTaskBackgroundRunner runner;
    private final AgentTaskQueryService queries;
    private final OpsServiceMapper serviceMapper;

    /**
     * 创建多 Agent 排障任务并提交后台执行，立即返回运行中的任务快照。
     *
     * @param serviceId 已登记目标服务 ID
     * @return 运行中的任务详情；结论由后台编排完成后经查询或推送获取
     */
    public AgentTaskDetail troubleshoot(String serviceId) {
        var target = inspection.requireVisibleService(serviceId);
        String username = SecurityUtils.getCurrentUsername();
        String tenant = SecurityUtils.getCurrentTenantId();
        if (username == null || tenant == null || target.getTenantId() == null) {
            throw new BusinessException(ErrorCode.TENANT_REQUIRED);
        }
        var task = persistence.beginTroubleshoot(target, tenant, username);
        runner.submit(task);
        return queries.detail(task.getId());
    }

    /**
     * 告警自动触发的后台排障入口：按租户与服务名称解析已登记服务，创建受控排障任务并移交后台。
     * 无登录上下文，归属以服务登记租户为准；同服务已有执行中诊断或排障任务时跳过，未登记服务不建任务。
     * 各失败路径仅记录日志，不影响告警快照与通知主流程。
     *
     * @param tenantId     告警规则归属租户 ID
     * @param serviceName  告警服务名称，与服务登记名称对应
     * @param sourceEventId 来源告警事件 ID，仅用于日志追溯
     */
    public void triggerForAlert(String tenantId, String serviceName, String sourceEventId) {
        if (!StringUtils.hasText(tenantId) || !StringUtils.hasText(serviceName)) {
            return;
        }
        OpsServiceEntity service = serviceMapper.selectOne(new LambdaQueryWrapper<OpsServiceEntity>()
                .eq(OpsServiceEntity::getTenantId, tenantId)
                .eq(OpsServiceEntity::getName, serviceName));
        if (service == null) {
            log.info("告警自动排障：服务 {} 未登记到租户 {}，跳过受控排障（事件 {}）", serviceName, tenantId, sourceEventId);
            return;
        }
        if (persistence.existsActiveDiagnosis(service.getTenantId(), service.getId())
                || persistence.existsActiveTroubleshoot(service.getTenantId(), service.getId())) {
            log.info("告警自动排障：服务 {} 已有执行中诊断或排障任务，跳过重复触发（事件 {}）",
                    serviceName, sourceEventId);
            return;
        }
        var task = persistence.beginTroubleshoot(service, tenantId, "system", sourceEventId);
        runner.submit(task);
        log.info("告警自动排障：已创建受控排障任务 {}，服务 {}（事件 {}）", task.getId(), serviceName, sourceEventId);
    }
}
