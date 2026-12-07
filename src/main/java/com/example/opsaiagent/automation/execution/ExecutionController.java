package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.audit.annotation.AuditLog;
import com.example.opsaiagent.automation.execution.dto.ExecutionDetail;
import com.example.opsaiagent.automation.execution.dto.ExecutionSummary;
import com.example.opsaiagent.common.api.ApiResponse;
import com.example.opsaiagent.ratelimit.annotation.RateLimit;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 受控变更执行入口；适配器为测试环境占位，不产生真实变更。 */
@RestController
@RequestMapping("/api/agent-executions")
@RequiredArgsConstructor
public class ExecutionController {

    private final ExecutionService service;

    /**
     * 查询单条执行详情。
     * @param id 执行记录 ID
     * @return 执行详情
     */
    @Operation(summary = "查询执行详情")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('diagnosis:read')")
    @GetMapping("/{id}")
    public ApiResponse<ExecutionDetail> detail(@PathVariable String id) {
        return ApiResponse.success(service.detail(id));
    }

    /**
     * 列出可见执行记录。
     * @param serviceId 可选服务 ID
     * @param status 可选状态
     * @param limit 上限 1～50，默认 20
     * @return 执行摘要列表
     */
    @Operation(summary = "查询执行记录列表")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('diagnosis:read')")
    @GetMapping
    public ApiResponse<List<ExecutionSummary>> list(@RequestParam(required = false) String serviceId,
                                                    @RequestParam(required = false) String status,
                                                    @RequestParam(defaultValue = "20") int limit) {
        return ApiResponse.success(service.list(serviceId, status, limit));
    }

    /**
     * 由审核通过的建议生成执行记录并完成 dry-run 预检。
     * @param recommendationId 来源建议 ID
     * @return 执行详情
     */
    @Operation(summary = "生成执行 dry-run 预览")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('execution:operate')")
    @RateLimit(key = "executionPrepare", limit = 10, period = 60, dimension = RateLimit.Dimension.USER)
    @AuditLog(operation = "EXECUTION_PREPARE", description = "生成受控变更 dry-run 预览")
    @PostMapping("/from-recommendation/{recommendationId}")
    public ApiResponse<ExecutionDetail> prepare(@PathVariable String recommendationId) {
        return ApiResponse.success(service.prepareFromRecommendation(recommendationId));
    }

    /**
     * 执行二次批准。
     * @param id 执行记录 ID
     * @param request 批准请求
     * @return 更新后的执行详情
     */
    @Operation(summary = "执行二次批准")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('execution:operate')")
    @RateLimit(key = "executionApprove", limit = 20, period = 60, dimension = RateLimit.Dimension.USER)
    @AuditLog(operation = "EXECUTION_APPROVE", description = "二次批准受控变更")
    @PostMapping("/{id}/approve")
    public ApiResponse<ExecutionDetail> approve(@PathVariable String id, @RequestBody ApproveRequest request) {
        return ApiResponse.success(service.approve(id, request.comment()));
    }

    /**
     * 触发受控执行（占位适配器不产生真实变更）。
     * @param id 执行记录 ID
     * @return 更新后的执行详情
     */
    @Operation(summary = "触发受控执行")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('execution:operate')")
    @RateLimit(key = "executionRun", limit = 3, period = 60, dimension = RateLimit.Dimension.USER)
    @AuditLog(operation = "EXECUTION_RUN", description = "编排部署与验证对账")
    @PostMapping("/{id}/execute")
    public ApiResponse<ExecutionDetail> execute(@PathVariable String id) {
        return ApiResponse.success(service.execute(id));
    }

    /**
     * 取消尚未部署的执行记录。
     * @param id 执行记录 ID
     * @param request 取消请求
     * @return 更新后的执行详情
     */
    @Operation(summary = "取消执行记录")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('execution:operate')")
    @RateLimit(key = "executionCancel", limit = 20, period = 60, dimension = RateLimit.Dimension.USER)
    @AuditLog(operation = "EXECUTION_CANCEL", description = "取消受控变更记录")
    @PostMapping("/{id}/cancel")
    public ApiResponse<ExecutionDetail> cancel(@PathVariable String id, @RequestBody ApproveRequest request) {
        return ApiResponse.success(service.cancel(id, request.comment()));
    }

    /**
     * 审批 / 取消请求体。
     * @param comment 意见，可选
     */
    public record ApproveRequest(String comment) {
    }
}
