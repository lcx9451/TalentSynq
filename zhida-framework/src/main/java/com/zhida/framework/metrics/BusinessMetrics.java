package com.zhida.framework.metrics;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * 业务指标（Micrometer）。只放"排障和容量决策真的会用到"的少数几个，
 * 不做全链路埋点——指标越多，维护成本和误报越多。
 *
 * <p>命名沿用 Spring 习惯（前缀 zhida.，点号分隔），可用
 * {@code GET /actuator/metrics/zhida.llm.calls} 直接看样本数与 tag 分布。
 * 接 Prometheus 只需加 micrometer-registry-prometheus 依赖（本机离线仓库没有，故未启用）。
 */
@Component
public class BusinessMetrics {

    private final MeterRegistry registry;

    public BusinessMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    /** 每次 AI 调用：成功/失败计数 + 时延。tag 用 scene 而不是 bizId，避免指标基数爆炸。 */
    public void llmCall(String scene, String provider, boolean success, long costMs) {
        String s = blank(scene, "unknown");
        registry.counter("zhida.llm.calls", "scene", s, "provider", blank(provider, "unknown"),
                "result", success ? "success" : "failure").increment();
        registry.timer("zhida.llm.latency", "scene", s).record(Math.max(0, costMs), TimeUnit.MILLISECONDS);
    }

    /** 配额被拒次数：突然飙升说明额度不够或有人在刷。 */
    public void quotaExceeded(String role) {
        registry.counter("zhida.quota.exceeded", "role", blank(role, "unknown")).increment();
    }

    /** 任务被判失败：reason=startup（重启遗留）/ stuck（长时间无进展）。 */
    public void taskFailed(String reason) {
        registry.counter("zhida.task.failed", "reason", blank(reason, "unknown")).increment();
    }

    private static String blank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
