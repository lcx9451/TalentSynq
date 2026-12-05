package com.zhida.framework.metrics;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** 业务指标：计数口径必须能对上，否则看板上全是废数。 */
class BusinessMetricsTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final BusinessMetrics metrics = new BusinessMetrics(registry);

    @Test
    void LLM调用按场景与结果分别计数并记录时延() {
        metrics.llmCall("RESUME_SCORE", "deepseek", true, 1200);
        metrics.llmCall("RESUME_SCORE", "deepseek", true, 800);
        metrics.llmCall("RESUME_SCORE", "deepseek", false, 0);

        assertEquals(2.0, registry.get("zhida.llm.calls")
                .tags("scene", "RESUME_SCORE", "provider", "deepseek", "result", "success").counter().count());
        assertEquals(1.0, registry.get("zhida.llm.calls")
                .tags("scene", "RESUME_SCORE", "provider", "deepseek", "result", "failure").counter().count());
        // 时延对失败调用也记录：超时/报错同样是"慢"的证据，只是不计入成功数
        assertEquals(3, registry.get("zhida.llm.latency").tag("scene", "RESUME_SCORE").timer().count());
    }

    @Test
    void 配额拒绝按角色计数() {
        metrics.quotaExceeded("CANDIDATE");
        metrics.quotaExceeded("CANDIDATE");

        assertEquals(2.0, registry.get("zhida.quota.exceeded").tag("role", "CANDIDATE").counter().count());
    }

    @Test
    void 任务失败按原因计数() {
        metrics.taskFailed("startup");
        metrics.taskFailed("stuck");
        metrics.taskFailed("stuck");

        assertEquals(1.0, registry.get("zhida.task.failed").tag("reason", "startup").counter().count());
        assertEquals(2.0, registry.get("zhida.task.failed").tag("reason", "stuck").counter().count());
    }

    @Test
    void 空场景归一到unknown避免出现空标签() {
        metrics.llmCall(null, null, true, 10);

        assertNotNull(registry.get("zhida.llm.calls")
                .tags("scene", "unknown", "provider", "unknown", "result", "success").counter());
    }
}
