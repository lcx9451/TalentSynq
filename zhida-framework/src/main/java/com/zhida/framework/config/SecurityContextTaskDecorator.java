package com.zhida.framework.config;

import org.springframework.core.task.TaskDecorator;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 把提交线程的登录态带进异步线程。
 *
 * <p>为什么需要它：{@code @Async} 方法跑在池线程上，而 {@link SecurityContextHolder} 默认是 ThreadLocal，
 * 异步线程里取不到当前用户。结果是异步链路（简历解析、报告生成、批量评语）产生的 AI 调用
 * 只能记到 anonymous 桶，成本算不到人头上。装饰器在任务提交时抓一份上下文，进线程后装上、退出时清掉。
 *
 * <p>注意：这是"归属传递"，不是"权限传递"——异步任务本身不做鉴权，只是记账时需要知道是谁触发的。
 */
public class SecurityContextTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable task) {
        SecurityContext captured = SecurityContextHolder.getContext();
        return () -> {
            try {
                SecurityContextHolder.setContext(captured);
                task.run();
            } finally {
                SecurityContextHolder.clearContext();
            }
        };
    }
}
