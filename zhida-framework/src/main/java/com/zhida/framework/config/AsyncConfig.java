package com.zhida.framework.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

/**
 * 异步任务执行器：JDK 21 虚拟线程。
 * AI 调用属于纯 IO 等待，虚拟线程让"4 核机器跑几十个并发 LLM 请求"不再需要调大平台线程池；
 * concurrencyLimit 是成本护栏，防止批量任务把上游配额打爆。
 * 同时开启定时任务（会话超时兜底等）。
 */
@Configuration
@EnableAsync
@EnableScheduling
public class AsyncConfig {

    /** 同时执行的异步任务上限（超出排队，不拒绝）。 */
    private static final int CONCURRENCY_LIMIT = 200;

    @Bean("taskExecutor")
    public AsyncTaskExecutor taskExecutor() {
        SimpleAsyncTaskExecutor executor = new SimpleAsyncTaskExecutor("zhida-async-");
        executor.setVirtualThreads(true);
        executor.setConcurrencyLimit(CONCURRENCY_LIMIT);
        // 异步任务要能算出"这次 AI 调用是谁触发的"，否则成本只能记到 anonymous
        executor.setTaskDecorator(new SecurityContextTaskDecorator());
        return executor;
    }
}
