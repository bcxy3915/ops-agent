package com.example.opsaiagent.automation.diagnosis;

import com.example.opsaiagent.automation.dto.AgentTaskDetail;
import com.example.opsaiagent.automation.service.AgentTaskBackgroundRunner;
import com.example.opsaiagent.automation.service.AgentTaskQueryService;
import com.example.opsaiagent.automation.service.InspectionTaskPersistence;
import com.example.opsaiagent.common.error.ErrorCode;
import com.example.opsaiagent.exception.BusinessException;
import com.example.opsaiagent.inspection.service.InspectionService;
import com.example.opsaiagent.security.util.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** 独立于聊天的诊断入口：创建任务并移交后台有界取证，事务不跨模型与工具调用。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AutonomousDiagnosisService {
    private final InspectionService inspection;
    private final InspectionTaskPersistence persistence;
    private final AgentTaskBackgroundRunner runner;
    private final AgentTaskQueryService queries;

    /**
     * 创建诊断任务并提交后台执行，立即返回运行中的任务快照。
     *
     * @param serviceId 已登记目标服务 ID
     * @return 运行中的任务详情；结论由后台编排完成后经查询或推送获取
     */
    public AgentTaskDetail diagnose(String serviceId) {
        var target = inspection.requireVisibleService(serviceId);
        String username = SecurityUtils.getCurrentUsername();
        String tenant = SecurityUtils.getCurrentTenantId();
        if (username == null || tenant == null || target.getTenantId() == null) {
            throw new BusinessException(ErrorCode.TENANT_REQUIRED);
        }
        var task = persistence.beginDiagnosis(target, tenant, username);
        runner.submit(task);
        return queries.detail(task.getId());
    }
}
