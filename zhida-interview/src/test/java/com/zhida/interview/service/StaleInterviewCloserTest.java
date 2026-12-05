package com.zhida.interview.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.zhida.framework.config.entity.SysConfig;
import com.zhida.framework.config.mapper.SysConfigMapper;
import com.zhida.interview.entity.InterviewSession;
import com.zhida.interview.mapper.InterviewSessionMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 僵尸会话兜底：ONGOING 超过阈值自动置为 FINISHED；阈值默认 2 小时并限幅 1~72。 */
@ExtendWith(MockitoExtension.class)
class StaleInterviewCloserTest {

    /** LambdaUpdateWrapper 依赖 MyBatis-Plus 的实体元数据缓存，单测里需要手动建一次。 */
    @BeforeAll
    static void initTableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""),
                InterviewSession.class);
    }

    @Mock
    private InterviewSessionMapper sessionMapper;

    @Mock
    private SysConfigMapper configMapper;

    @InjectMocks
    private StaleInterviewCloser closer;

    @Test
    void closesStaleSessionsOnce() {
        when(configMapper.selectById(any())).thenReturn(null);
        when(sessionMapper.update(any(), any())).thenReturn(2);

        closer.closeStaleSessions();

        verify(sessionMapper, times(1)).update(any(), any());
    }

    @Test
    void configMissingFallsBackToDefault() {
        when(configMapper.selectById(any())).thenReturn(null);

        assertEquals(2, closer.staleHours());
    }

    @Test
    void thresholdIsClamped() {
        SysConfig config = new SysConfig();
        when(configMapper.selectById(any())).thenReturn(config);

        config.setConfigValue("0");
        assertEquals(1, closer.staleHours());

        config.setConfigValue("999");
        assertEquals(72, closer.staleHours());

        config.setConfigValue("abc");
        assertEquals(2, closer.staleHours());
    }
}
