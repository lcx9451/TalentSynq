package com.zhida.framework.audit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记需要审计的管理端操作。方法成功返回后写一条 sys_audit_log；抛异常则不写（失败操作另有访问日志）。
 *
 * <pre>
 * &#64;Audit(action = "llm_config.update", target = "llm_config")
 * </pre>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Audit {

    /** 动作标识，建议 "资源.动作"，如 llm_config.enable、user.disable。 */
    String action();

    /** 目标类型，如 llm_config / sys_user / sys_config。 */
    String target() default "";
}
