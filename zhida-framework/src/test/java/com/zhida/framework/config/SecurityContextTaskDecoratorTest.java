package com.zhida.framework.config;

import com.zhida.framework.security.LoginUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** 异步线程要能拿到提交线程的登录态，且用完必须清掉（否则虚拟线程复用时串号）。 */
class SecurityContextTaskDecoratorTest {

    private final SecurityContextTaskDecorator decorator = new SecurityContextTaskDecorator();

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void 提交线程的登录态被带进工作线程() throws Exception {
        LoginUser user = new LoginUser(9L, "hr", "x", "HR");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));

        AtomicReference<Long> seen = new AtomicReference<>();
        Runnable wrapped = decorator.decorate(() -> seen.set(
                SecurityContextHolder.getContext().getAuthentication() == null
                        ? null
                        : ((LoginUser) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getId()));

        SecurityContextHolder.clearContext();
        Thread worker = new Thread(wrapped);
        worker.start();
        worker.join();

        assertEquals(9L, seen.get());
    }

    @Test
    void 跑完清空上下文避免串号() throws Exception {
        LoginUser user = new LoginUser(2L, "hr", "x", "HR");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));

        AtomicReference<Object> after = new AtomicReference<>("unset");
        Runnable wrapped = decorator.decorate(() -> {
            // 任务内部再挂一个身份：如果 finally 没清，工作线程上就会残留到下一次复用
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(new LoginUser(3L, "admin", "x", "ADMIN"), null));
        });
        Thread worker = new Thread(() -> {
            wrapped.run();
            after.set(SecurityContextHolder.getContext().getAuthentication());
        });
        worker.start();
        worker.join();

        assertNull(after.get());
    }
}
