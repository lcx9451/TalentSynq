package com.zhida.framework.task;

import com.zhida.framework.metrics.BusinessMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 任务善后逻辑：重启遗留任务与运行期卡死任务都必须能自愈到 FAILED。 */
class StaleTaskCloserTest {

    private final SysTaskMapper mapper = mock(SysTaskMapper.class);

    private StaleTaskCloser closer(boolean recoverOnStartup, long stuckMinutes) {
        StaleTaskCloser closer = new StaleTaskCloser(mapper, new BusinessMetrics(new SimpleMeterRegistry()));
        ReflectionTestUtils.setField(closer, "recoverOnStartup", recoverOnStartup);
        ReflectionTestUtils.setField(closer, "stuckMinutes", stuckMinutes);
        return closer;
    }

    /** updateById 在 MyBatis-Plus 里同时有单条与集合两个重载，这里给匹配器一个明确类型。 */
    private static SysTask anyTask() {
        return org.mockito.ArgumentMatchers.any();
    }

    private SysTask task(long id, String status) {
        SysTask task = new SysTask();
        task.setId(id);
        task.setStatus(status);
        return task;
    }

    @Test
    void 启动恢复把遗留任务全部置为失败() {
        when(mapper.selectList(any())).thenReturn(List.of(task(1L, "PENDING"), task(2L, "RUNNING")));

        int n = closer(true, 30).recoverOnStartup();

        assertEquals(2, n);
        verify(mapper, times(2)).updateById(anyTask());
    }

    @Test
    void 定时扫描只对卡死任务写失败() {
        when(mapper.selectList(any())).thenReturn(List.of(task(7L, "RUNNING"), task(8L, "RUNNING")));

        closer(true, 30).sweepStuck();

        verify(mapper, times(2)).updateById(anyTask());
    }

    @Test
    void 没有卡死任务时不写库() {
        when(mapper.selectList(any())).thenReturn(List.of());

        assertEquals(0, closer(true, 30).recoverOnStartup());
        verify(mapper, never()).updateById(anyTask());
    }

    @Test
    void 单条写失败不影响其余任务() {
        SysTask bad = task(1L, "RUNNING");
        SysTask good = task(2L, "RUNNING");
        when(mapper.selectList(any())).thenReturn(List.of(bad, good));
        when(mapper.updateById(anyTask()))
                .thenThrow(new RuntimeException("lock wait timeout"))
                .thenReturn(1);

        assertEquals(1, closer(true, 30).recoverOnStartup());
    }

    @Test
    void 多实例部署开关打开时不清理遗留任务() {
        closer(false, 30).run(null);
        verify(mapper, never()).selectList(any());
        verify(mapper, never()).updateById(anyTask());
    }
}

