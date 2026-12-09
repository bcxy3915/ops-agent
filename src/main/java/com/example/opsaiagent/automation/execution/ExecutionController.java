package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.audit.annotation.AuditLog;
import com.example.opsaiagent.automation.execution.dto.ExecutionDetail;
import com.example.opsaiagent.automation.execution.dto.ExecutionSummary;
import com.example.opsaiagent.common.api.ApiResponse;
import com.example.opsaiagent.ratelimit.annotation.RateLimit;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import reactor.core.publisher.Flux;

import java.util.List;

/** 受控变更执行入口；部署方式当前仅接入本机（LOCAL），容器 / 云部署预留。 */
@RestController
@RequestMapping("/api/agent-executions")
@RequiredArgsConstructor
public class ExecutionController {

    private final ExecutionService service;
    private final ArtifactStore artifacts;
    private final ExecutionEventBus eventBus;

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
     * 订阅执行详情变更（SSE）：首条推送当前快照，之后状态迁移 / 步骤落库时推送最新详情；终态后关闭流。
     * 可见性校验与详情接口一致；总线为单实例内存实现，多实例下跨实例推送不保证，前端轮询兜底。
     *
     * @param id 执行记录 ID
     * @return 详情事件流
     */
    @Operation(summary = "订阅执行详情变更（SSE）")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('diagnosis:read')")
    @GetMapping(value = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE + "; charset=utf-8")
    public Flux<ServerSentEvent<ExecutionDetail>> events(@PathVariable String id) {
        ExecutionDetail snapshot = service.detail(id);
        return Flux.concat(Flux.just(snapshot), eventBus.subscribe(id).map(signal -> service.detail(id)))
                .map(detail -> ServerSentEvent.<ExecutionDetail>builder(detail).build());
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
     * 由审核通过的建议生成执行记录（待预览状态）。
     * @param recommendationId 来源建议 ID
     * @param request 生成请求，含部署方式（默认 LOCAL）
     * @return 执行详情
     */
    @Operation(summary = "生成执行记录")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('execution:operate')")
    @RateLimit(key = "executionPrepare", limit = 10, period = 60, dimension = RateLimit.Dimension.USER)
    @AuditLog(operation = "EXECUTION_PREPARE", description = "生成受控变更执行记录")
    @PostMapping("/from-recommendation/{recommendationId}")
    public ApiResponse<ExecutionDetail> prepare(@PathVariable String recommendationId,
                                                @RequestBody(required = false) PrepareRequest request) {
        return ApiResponse.success(service.prepareFromRecommendation(recommendationId,
                request == null ? null : request.deployMode()));
    }

    /**
     * 生成 dry-run 只读预检预览；REDEPLOY 需先上传产物。
     * @param id 执行记录 ID
     * @return 更新后的执行详情
     */
    @Operation(summary = "生成 dry-run 预览")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('execution:operate')")
    @RateLimit(key = "executionDryRun", limit = 10, period = 60, dimension = RateLimit.Dimension.USER)
    @AuditLog(operation = "EXECUTION_DRY_RUN", description = "生成 dry-run 只读预检")
    @PostMapping("/{id}/dry-run")
    public ApiResponse<ExecutionDetail> dryRun(@PathVariable String id) {
        return ApiResponse.success(service.dryRun(id));
    }

    /**
     * 上传部署产物（.jar），登记文件名 / 大小 / SHA-256 到制品目录。
     * @param id 执行记录 ID
     * @param file 上传的 jar 文件
     * @param note 版本说明，可选
     * @return 更新后的执行详情
     */
    @Operation(summary = "上传部署产物")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('execution:operate')")
    @RateLimit(key = "executionUpload", limit = 10, period = 60, dimension = RateLimit.Dimension.USER)
    @AuditLog(operation = "EXECUTION_UPLOAD_ARTIFACT", description = "上传受控部署产物")
    @PostMapping("/{id}/artifact")
    public ApiResponse<ExecutionDetail> uploadArtifact(@PathVariable String id,
                                                       @RequestParam("file") MultipartFile file,
                                                       @RequestParam(required = false) String note) {
        ArtifactStore.StoredArtifact stored = artifacts.save(id, file);
        return ApiResponse.success(service.registerArtifact(id, stored.name(), stored.size(),
                stored.digest(), note));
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
     * 触发补偿：把失败的重新部署现场回退到变更前快照并补偿后对账，后台执行。
     * @param id 执行记录 ID
     * @return 更新后的执行详情
     */
    @Operation(summary = "触发补偿")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('execution:operate')")
    @RateLimit(key = "executionCompensate", limit = 3, period = 60, dimension = RateLimit.Dimension.USER)
    @AuditLog(operation = "EXECUTION_COMPENSATE", description = "补偿回退失败的受控变更")
    @PostMapping("/{id}/compensate")
    public ApiResponse<ExecutionDetail> compensate(@PathVariable String id) {
        return ApiResponse.success(service.compensate(id));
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

    /**
     * 生成执行请求体。
     * @param deployMode 部署方式：LOCAL（默认）、CONTAINER / CLOUD（预留）
     */
    public record PrepareRequest(String deployMode) {
    }
}
