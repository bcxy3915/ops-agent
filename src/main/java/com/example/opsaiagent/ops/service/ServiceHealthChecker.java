package com.example.opsaiagent.ops.service;

import com.example.opsaiagent.common.error.ErrorCode;
import com.example.opsaiagent.exception.BusinessException;
import com.example.opsaiagent.registry.ServiceInfo;
import com.example.opsaiagent.registry.ServiceRegistry;
import com.example.opsaiagent.resilience.RestClientFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.ResourceAccessException;

@Slf4j
@Component
@RequiredArgsConstructor
public class ServiceHealthChecker {

    private final OpsServiceManager serviceManager;
    private final ServiceRegistry serviceRegistry;
    private final RestClient restClient = RestClientFactory.builder().build();

    /**
     * 立即检查一次指定服务的健康状态，返回最新状态
     * 状态口径：UP 健康；DOWN 端点可达但不健康；UNREACHABLE 连接不可达或超时；UNKNOWN 响应无法识别。
     * @param name 服务名称
     * @return 服务健康状态
     */
    public String checkNow(String name) {
        ServiceInfo info = serviceRegistry.getByName(name);
        if (info == null) {
            throw new BusinessException(ErrorCode.SERVICE_NOT_FOUND, "服务不存在: " + name);
        }

        String status;
        try {
            String url = info.getBaseUrl() + info.getHealthPath();
            String body = restClient.get().uri(url).retrieve().body(String.class);
            if (body != null && body.contains("\"status\":\"UP\"")) {
                status = "UP";
            } else if (body != null && body.contains("\"status\":\"DOWN\"")) {
                status = "DOWN";
            } else {
                status = "UNKNOWN";
            }
        } catch (ResourceAccessException unreachable) {
            log.warn("健康检查连接不可达: {} - {}", name, unreachable.getMessage());
            status = "UNREACHABLE";
        } catch (Exception failure) {
            log.warn("健康检查失败: {} - {}", name, failure.getMessage());
            status = "DOWN";
        }

        // 更新数据库
        String finalStatus = status;
        serviceManager.findByName(name).ifPresent(entity ->
                serviceManager.updateStatus(entity.getId(), finalStatus));

        return status;
    }
}