package com.yourname.donation.shared.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourname.donation.shared.web.RequestIdFilter;
import org.slf4j.MDC;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Ghi nhật ký kiểm toán (audit_logs: chỉ thêm). Ghi qua JDBC cùng kết nối/transaction với nghiệp vụ gọi nó,
 * nên bút toán và dấu vết luôn đi cùng nhau.
 */
@Service
public class AuditLogService {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public AuditLogService(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    public void record(Long actorId, String action, String entityType, String entityId, Object oldValue, Object newValue) {
        Long actor = actorId != null ? actorId : currentUserId();
        jdbc.update("""
                        INSERT INTO audit_logs (actor_id, action, entity_type, entity_id, old_value, new_value,
                                                ip_address, user_agent, request_id)
                        VALUES (?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, ?)""",
                actor, action, entityType, entityId, toJson(oldValue), toJson(newValue),
                clientIp(), truncate(userAgent(), 300), MDC.get(RequestIdFilter.MDC_KEY));
    }

    /** Không truyền người thực hiện thì lấy người đang đăng nhập; job/webhook (không có người dùng) thì để trống. */
    private static Long currentUserId() {
        var authentication = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof java.security.Principal principal) {
            try {
                return Long.valueOf(principal.getName());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return "{\"error\":\"không thể chuyển sang JSON\"}";
        }
    }

    private static String clientIp() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        return attributes instanceof ServletRequestAttributes servlet ? servlet.getRequest().getRemoteAddr() : null;
    }

    private static String userAgent() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        return attributes instanceof ServletRequestAttributes servlet ? servlet.getRequest().getHeader("User-Agent") : null;
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
