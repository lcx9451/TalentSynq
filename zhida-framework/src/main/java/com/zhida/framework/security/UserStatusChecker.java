package com.zhida.framework.security;

/**
 * 用户状态校验。
 *
 * <p>JWT 只能证明"这张令牌签发给了谁"，不能证明账号现在仍然可用；
 * 管理员禁用账号后，需要回查数据源让已签发的令牌立即失效。
 * 实现放在业务域（zhida-system），取不到实现时由过滤器按"放行"处理，避免框架单测缺少 Bean 时全部 401。
 */
public interface UserStatusChecker {

    boolean isActive(Long userId);
}
