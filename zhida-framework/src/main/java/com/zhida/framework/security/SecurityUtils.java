package com.zhida.framework.security;

import com.zhida.common.exception.BizException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** 获取当前登录用户的工具类。 */
public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static LoginUser current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser user) {
            return user;
        }
        throw new BizException(401, "未登录");
    }

    public static Long currentId() {
        return current().getId();
    }

    /** 当前登录用户，未登录返回 null（异步线程、系统内部调用用）。 */
    public static LoginUser currentOrNull() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser user) {
            return user;
        }
        return null;
    }

    public static String currentRole() {
        return current().getRole();
    }

    public static boolean isAdmin() {
        return current().isAdmin();
    }
}
