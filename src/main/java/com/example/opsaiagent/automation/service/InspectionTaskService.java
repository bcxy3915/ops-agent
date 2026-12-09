package com.example.opsaiagent.automation.service;

import com.example.opsaiagent.automation.dto.AgentTaskDetail;
import com.example.opsaiagent.common.error.ErrorCode;
import com.example.opsaiagent.exception.BusinessException;
import com.example.opsaiagent.inspection.service.InspectionService;
import com.example.opsaiagent.security.util.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** 巡检任务入口：创建任务并移交后台只读采集，事务不跨网络采集。 */
@Service
@Slf4j
@RequiredArgsConstructor
public class InspectionTaskService {
    private final InspectionService inspection;
    private final InspectionTaskPersistence persistence;
    private final AgentTaskBackgroundRunner runner;
    private final AgentTaskQueryService queries;

    /**
     * 创建巡检任务并提交后台执行，立即返回运行中的任务快照。
     *
     * @param serviceId 已登记服务 ID
     * @return 运行中的任务详情；结果由后台采集完成后经查询或推送获取
     */
    public AgentTaskDetail run(String serviceId) {
        var target = inspection.requireVisibleService(serviceId);
        String username = SecurityUtils.getCurrentUsername();
        String requesterTenant = SecurityUtils.getCurrentTenantId();
        if (username == null || requesterTenant == null || requesterTenant.isBlank()
                || target.getTenantId() == null || target.getTenantId().isBlank()) {
            throw new BusinessException(ErrorCode.TENANT_REQUIRED, "缺少可信发起身份或目标租户");
        }
        var task = persistence.begin(target, requesterTenant, username, null);
        runner.submit(task);
        return queries.detail(task.getId());
    }
}
