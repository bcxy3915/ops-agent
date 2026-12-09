package com.example.opsaiagent.agent.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 底层取证报告状态到统一观察状态的归一工具。
 *
 * 各只读工具内部状态口径不同（AVAILABLE/PARTIAL/UNAVAILABLE/TRUNCATED/INVALID，
 * 以及探针/巡检的 HEALTHY/ABNORMAL/INSUFFICIENT_EVIDENCE），本工具只在证据载体层归一为
 * {@link ObservationStatus}，不改动底层报告自身的健康结论字段。
 */
public final class ObservationClassifier {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ObservationClassifier() {
    }

    /**
     * 把底层状态串归一为统一观察状态。
     *
     * @param raw 底层状态串，可为空
     * @return 归一后的观察状态；空或未知口径返回 UNKNOWN
     */
    public static ObservationStatus fromStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return ObservationStatus.UNKNOWN;
        }
        return switch (raw.trim().toUpperCase()) {
            case "UNAVAILABLE" -> ObservationStatus.UNAVAILABLE;
            case "PARTIAL", "TRUNCATED", "INVALID", "INSUFFICIENT_EVIDENCE" -> ObservationStatus.PARTIAL;
            case "AVAILABLE", "HEALTHY", "ABNORMAL", "UP", "DOWN" -> ObservationStatus.AVAILABLE;
            default -> ObservationStatus.UNKNOWN;
        };
    }

    /**
     * 从载荷提取采集观察状态；载荷为空或无可识别状态时返回 UNKNOWN。
     *
     * 指标窗这类内含前后两个窗口的载荷，任一窗口部分/不可用即按最弱口径归类。
     *
     * @param payload 取证载荷，可为 Map、JsonNode、POJO 或空
     * @return 归一后的观察状态
     */
    public static ObservationStatus classify(Object payload) {
        if (payload == null) {
            return ObservationStatus.UNKNOWN;
        }
        String outer = readString(payload, "status");
        ObservationStatus outerStatus = fromStatus(outer);
        if (outerStatus != ObservationStatus.UNKNOWN) {
            return outerStatus;
        }
        ObservationStatus weakest = null;
        for (String window : new String[]{"previous", "current"}) {
            String inner = readNestedString(payload, window, "status");
            ObservationStatus innerStatus = fromStatus(inner);
            weakest = weaker(weakest, innerStatus);
        }
        return weakest == null ? ObservationStatus.UNKNOWN : weakest;
    }

    /**
     * 提取载荷自带的健康/可达结论，原样透传给前端；无可识别结论时返回空。
     *
     * @param payload 取证载荷
     * @return 健康结论串，可为空
     */
    public static String healthStatus(Object payload) {
        return readString(payload, "status");
    }

    /**
     * 取两个观察状态中更弱的一个，用于多窗口聚合。
     *
     * @param left 左状态
     * @param right 右状态
     * @return 较弱状态
     */
    private static ObservationStatus weaker(ObservationStatus left, ObservationStatus right) {
        if (right == null || right == ObservationStatus.UNKNOWN) {
            return left;
        }
        if (left == null || left == ObservationStatus.UNKNOWN) {
            return right;
        }
        return rank(right) > rank(left) ? right : left;
    }

    private static int rank(ObservationStatus status) {
        return switch (status) {
            case AVAILABLE -> 0;
            case PARTIAL -> 1;
            case UNAVAILABLE -> 2;
            case UNKNOWN -> 3;
        };
    }

    private static String readString(Object payload, String key) {
        JsonNode node = toNode(payload);
        if (node == null) {
            return null;
        }
        JsonNode value = node.get(key);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static String readNestedString(Object payload, String parent, String key) {
        JsonNode node = toNode(payload);
        if (node == null) {
            return null;
        }
        JsonNode inner = node.get(parent);
        if (inner == null) {
            return null;
        }
        JsonNode value = inner.get(key);
        return value == null || value.isNull() ? null : value.asText();
    }

    /**
     * 把任意取证载荷归一为 JSON 树；POJO、Map 与 JsonNode 均可下钻读取，转换失败返回空。
     *
     * @param payload 取证载荷，可为 Map、JsonNode、POJO 或空
     * @return 归一后的 JSON 树，无法识别时为空
     */
    private static JsonNode toNode(Object payload) {
        if (payload == null) {
            return null;
        }
        if (payload instanceof JsonNode node) {
            return node;
        }
        try {
            return MAPPER.valueToTree(payload);
        } catch (Exception failure) {
            return null;
        }
    }
}
