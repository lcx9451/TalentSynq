package com.zhida.framework.security;

import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** 从 Authorization: Bearer xxx 解析登录态写入 SecurityContext。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    /** 账号禁用后令牌立即失效；缺实现时（如框架单测）按可用处理。 */
    private final ObjectProvider<UserStatusChecker> statusChecker;

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            try {
                Claims claims = jwtUtil.parse(header.substring(7));
                LoginUser user = new LoginUser(
                        claims.get("uid", Long.class),
                        claims.getSubject(),
                        null,
                        claims.get("role", String.class));
                UserStatusChecker checker = statusChecker.getIfAvailable();
                if (checker != null && !checker.isActive(user.getId())) {
                    // 令牌本身有效，但账号已被禁用/删除：保持未认证，由认证入口点返回 401
                    log.debug("账号不可用，令牌作废: uid={}", user.getId());
                } else {
                    UsernamePasswordAuthenticationToken auth =
                            new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
                    auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(auth);
                }
            } catch (Exception ignored) {
                // 令牌无效/过期：保持未认证，由认证入口点统一返回 401
            }
        }
        chain.doFilter(request, response);
    }
}
