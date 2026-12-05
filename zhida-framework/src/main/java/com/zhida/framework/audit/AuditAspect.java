package com.zhida.framework.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhida.framework.audit.entity.AuditLog;
import com.zhida.framework.audit.mapper.AuditLogMapper;
import com.zhida.framework.security.LoginUser;
import com.zhida.framework.security.SecurityUtils;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * {@link Audit} 切面：方法成功后写一条审计记录。
 *
 * <p>两条硬约束：
 * <ul>
 *   <li>审计失败不能影响业务——写库异常只记 WARN；</li>
 *   <li>detail 必须脱敏——密码、apiKey、token 一律替换成 {@code ***} 再落库。</li>
 * </ul>
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class AuditAspect {

    private static final int MAX_DETAIL = 2000;
    private static final Pattern SENSITIVE = Pattern.compile(
            "(?i)(\"[^\"]*(?:apiKey|password|secret|token)[^\"]*\"\\s*:\\s*\")([^\"]*)\"");

    private final AuditLogMapper auditLogMapper;
    private final ObjectMapper objectMapper;

    @Around("@annotation(audit)")
    public Object around(ProceedingJoinPoint joinPoint, Audit audit) throws Throwable {
        Object result = joinPoint.proceed();
        try {
            write(joinPoint, audit);
        } catch (Exception e) {
            log.warn("[AUDIT] 写审计日志失败 action={}: {}", audit.action(), e.getMessage());
        }
        return result;
    }

    private void write(ProceedingJoinPoint joinPoint, Audit audit) {
        LoginUser user = SecurityUtils.current();
        AuditLog entry = new AuditLog();
        entry.setOperatorId(user.getId());
        entry.setOperatorName(user.getUsername());
        entry.setRole(user.getRole());
        entry.setAction(audit.action());
        entry.setTargetType(audit.target().isBlank() ? null : audit.target());
        entry.setTargetId(targetId(joinPoint.getArgs()));
        entry.setDetail(redact(argsJson(joinPoint.getArgs())));
        entry.setIp(clientIp());
        entry.setRequestId(MDC.get("requestId"));
        entry.setResult("SUCCESS");
        entry.setCreateTime(LocalDateTime.now());
        auditLogMapper.insert(entry);
    }

    /** 第一个数字/字符串参数视为目标主键（Controller 里通常是 @PathVariable id）。 */
    private String targetId(Object[] args) {
        for (Object arg : args) {
            if (arg instanceof Number || arg instanceof String) {
                String value = String.valueOf(arg);
                return value.length() > 64 ? value.substring(0, 64) : value;
            }
        }
        return null;
    }

    /** 入参摘要：跳过请求/响应/文件类参数，其余序列化成 JSON。 */
    private String argsJson(Object[] args) {
        List<Object> payload = new ArrayList<>();
        for (Object arg : args) {
            if (arg == null || arg instanceof ServletRequest || arg instanceof ServletResponse
                    || arg instanceof MultipartFile || arg instanceof byte[]) {
                continue;
            }
            payload.add(arg);
        }
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (Exception e) {
            return "[unserializable]";
        }
    }

    /** 敏感字段值替换为 ***，并截断超长内容。 */
    String redact(String json) {
        if (json == null) {
            return null;
        }
        String masked = SENSITIVE.matcher(json).replaceAll("$1***\"");
        return masked.length() > MAX_DETAIL ? masked.substring(0, MAX_DETAIL) + "…" : masked;
    }

    private String clientIp() {
        try {
            if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
                HttpServletRequest request = attrs.getRequest();
                String forwarded = request.getHeader("X-Forwarded-For");
                if (forwarded != null && !forwarded.isBlank()) {
                    return forwarded.split(",")[0].trim();
                }
                return request.getRemoteAddr();
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
