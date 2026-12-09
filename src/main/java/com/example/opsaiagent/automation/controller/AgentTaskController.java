package com.example.opsaiagent.automation.controller;

import com.example.opsaiagent.audit.annotation.AuditLog;
import com.example.opsaiagent.automation.dto.AgentTaskDetail;
import com.example.opsaiagent.automation.dto.AgentTaskSummary;
import com.example.opsaiagent.automation.service.AgentTaskQueryService;
import com.example.opsaiagent.automation.service.InspectionTaskPersistence;
import com.example.opsaiagent.automation.service.InspectionTaskService;
import com.example.opsaiagent.automation.diagnosis.AutonomousDiagnosisService;
import com.example.opsaiagent.automation.troubleshoot.TroubleshootService;
import com.example.opsaiagent.common.api.ApiResponse;
import com.example.opsaiagent.common.error.ErrorCode;
import com.example.opsaiagent.exception.BusinessException;
import com.example.opsaiagent.ratelimit.annotation.RateLimit;
import com.example.opsaiagent.runtime.core.TaskEventBus;
import com.example.opsaiagent.security.util.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.util.List;

/** 持久化巡检任务入口，与既有即时巡检接口分别使用。 */
@RestController
@RequestMapping("/api/agent-tasks")
@RequiredArgsConstructor
public class AgentTaskController {
    private final InspectionTaskService inspections;
    private final AgentTaskQueryService queries;
    private final AutonomousDiagnosisService diagnoses;
    private final TroubleshootService troubleshoots;
    private final InspectionTaskPersistence persistence;
    private final TaskEventBus eventBus;

    /**
     * 创建多 Agent 并行排障任务：SQL/日志/指标/探针取证 + 根因综合 + 建议。
     * @param serviceId 已登记服务 ID
     * @return 任务、取证步骤与排障证据
     */
    @Operation(summary = "创建并执行多 Agent 只读排障")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('diagnosis:trigger')")
    @RateLimit(key = "troubleshoot", limit = 3, period = 60, dimension = RateLimit.Dimension.USER)
    @AuditLog(operation = "MULTI_AGENT_TROUBLESHOOT", description = "执行多 Agent 只读排障")
    @PostMapping("/services/{serviceId}/troubleshoot")
    public ApiResponse<AgentTaskDetail> troubleshoot(@PathVariable String serviceId) {
        return ApiResponse.success(troubleshoots.troubleshoot(serviceId));
    }

    /**
     * 创建持久化有界自主诊断任务，不允许部署或修改目标。
     * @param serviceId 已登记服务 ID
     * @return 任务、动态步骤与诊断证据
     */
    @Operation(summary = "创建并执行只读自主诊断")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('diagnosis:trigger')")
    @RateLimit(key = "autonomousDiagnosis", limit = 5, period = 60, dimension = RateLimit.Dimension.USER)
    @AuditLog(operation = "AUTONOMOUS_DIAGNOSIS", description = "执行有界只读自主诊断")
    @PostMapping("/services/{serviceId}/diagnosis")
    public ApiResponse<AgentTaskDetail> diagnose(@PathVariable String serviceId) {
        return ApiResponse.success(diagnoses.diagnose(serviceId));
    }

    /**
     * 同步执行一次具有持久化记录的只读巡检。
     * @param serviceId 已登记服务 ID
     * @return 任务、步骤与证据详情
     */
    @Operation(summary = "创建并执行持久化巡检任务")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('diagnosis:trigger')")
    @RateLimit(key = "inspectionTask", limit = 10, period = 60, dimension = RateLimit.Dimension.USER)
    @AuditLog(operation = "CREATE_INSPECTION_TASK", description = "创建并执行巡检任务")
    @PostMapping("/services/{serviceId}/inspection")
    public ApiResponse<AgentTaskDetail> run(@PathVariable String serviceId) {
        return ApiResponse.success(inspections.run(serviceId));
    }

    /**
     * 读取当前身份可见的任务详情。
     * @param taskId 任务 ID
     * @return 任务详情
     */
    @Operation(summary = "查询巡检任务详情")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('diagnosis:read')")
    @GetMapping("/{taskId}")
    public ApiResponse<AgentTaskDetail> detail(@PathVariable String taskId) {
        return ApiResponse.success(queries.detail(taskId));
    }

    /**
     * 按来源告警事件查询可见受控诊断任务，供告警详情关联诊断报告。
     * @param alertEventId 来源告警事件 ID
     * @return 关联的诊断任务详情列表，无关联返回空
     */
    @Operation(summary = "按告警事件查询受控诊断任务")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('diagnosis:read')")
    @GetMapping("/by-alert/{alertEventId}")
    public ApiResponse<List<AgentTaskDetail>> listByAlertEvent(@PathVariable String alertEventId) {
        return ApiResponse.success(queries.listByAlertEvent(alertEventId));
    }

    /**
     * 请求取消在途任务：不直接落终态，置取消请求标志，后台任务在步骤间隙协同停止落 CANCELED。
     * 已发出的模型 / 工具调用不保证撤销，目标状态需人工核对；终态记录不可取消。
     *
     * @param taskId 任务 ID
     * @return 取消请求后的任务详情
     */
    @Operation(summary = "请求取消在途任务")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('diagnosis:trigger')")
    @AuditLog(operation = "AGENT_TASK_CANCEL", description = "请求取消在途诊断 / 排障任务")
    @PostMapping("/{taskId}/cancel")
    public ApiResponse<AgentTaskDetail> cancel(@PathVariable String taskId) {
        queries.detail(taskId);
        String tenantId = SecurityUtils.getCurrentTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            throw new BusinessException(ErrorCode.TENANT_REQUIRED);
        }
        int rows = persistence.requestCancel(taskId, tenantId);
        if (rows != 1) {
            throw new BusinessException(ErrorCode.AGENT_TASK_STATE_INVALID, "任务已终态或不可取消");
        }
        return ApiResponse.success(queries.detail(taskId));
    }

    /**
     * 订阅任务详情变更（SSE）：首条推送当前快照，之后状态迁移 / 步骤落库时推送最新详情；终态后关闭流。
     * 可见性校验与详情接口一致；总线为单实例内存实现，多实例下跨实例推送不保证，前端轮询兜底。
     *
     * @param taskId 任务 ID
     * @return 详情事件流
     */
    @Operation(summary = "订阅任务详情变更（SSE）")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('diagnosis:read')")
    @GetMapping(value = "/{taskId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE + "; charset=utf-8")
    public Flux<ServerSentEvent<AgentTaskDetail>> events(@PathVariable String taskId) {
        AgentTaskDetail snapshot = queries.detail(taskId);
        return Flux.concat(Flux.just(snapshot), eventBus.subscribe(taskId).map(signal -> queries.detail(taskId)))
                .map(detail -> ServerSentEvent.<AgentTaskDetail>builder(detail).build());
    }

    /**
     * 有界查询当前服务最近任务。
     * @param serviceId 服务 ID
     * @param limit 上限 1～50，默认 20
     * @return 任务摘要列表
     */
    @Operation(summary = "查询服务最近巡检任务")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('diagnosis:read')")
    @GetMapping("/services/{serviceId}")
    public ApiResponse<List<AgentTaskSummary>> list(@PathVariable String serviceId,
                                                  @RequestParam(defaultValue = "20") int limit) {
        return ApiResponse.success(queries.list(serviceId, limit));
    }
}
