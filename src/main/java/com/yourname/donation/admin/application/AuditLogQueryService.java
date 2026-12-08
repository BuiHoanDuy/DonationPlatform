package com.yourname.donation.admin.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Tra cứu nhật ký kiểm toán: ai, làm gì, trên đối tượng nào, lúc nào, từ IP nào, giá trị trước/sau (spec §3.10). */
@Service
@Transactional(readOnly = true)
public class AuditLogQueryService {

    public record AuditLogView(Long id, Long actorId, String action, String entityType, String entityId, JsonNode oldValue,
                               JsonNode newValue, String ipAddress, String requestId, Instant createdAt) {
    }

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public AuditLogQueryService(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    public Page<AuditLogView> search(String entityType, String entityId, String action, Long actorId, int page, int size) {
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        add(where, args, "entity_type = ?", entityType);
        add(where, args, "entity_id = ?", entityId);
        add(where, args, "action = ?", action);
        add(where, args, "actor_id = ?", actorId);
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));

        Long total = jdbc.queryForObject("SELECT count(*) FROM audit_logs" + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(pageable.getPageSize());
        pageArgs.add(pageable.getOffset());
        List<AuditLogView> rows = jdbc.query("SELECT id, actor_id, action, entity_type, entity_id, old_value::text AS old_value, "
                        + "new_value::text AS new_value, ip_address, request_id, created_at FROM audit_logs" + where
                        + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?",
                (rs, i) -> new AuditLogView(rs.getLong("id"), (Long) rs.getObject("actor_id"), rs.getString("action"),
                        rs.getString("entity_type"), rs.getString("entity_id"), json(rs.getString("old_value")),
                        json(rs.getString("new_value")), rs.getString("ip_address"), rs.getString("request_id"),
                        rs.getTimestamp("created_at").toInstant()), pageArgs.toArray());
        return new PageImpl<>(rows, pageable, total == null ? 0 : total);
    }

    private static void add(StringBuilder where, List<Object> args, String condition, Object value) {
        if (value != null && !(value instanceof String s && s.isBlank())) {
            where.append(" AND ").append(condition);        // chỉ nối các điều kiện cố định; giá trị đi qua tham số ?
            args.add(value);
        }
    }

    private JsonNode json(String text) {
        try {
            return text == null ? null : objectMapper.readTree(text);
        } catch (Exception e) {
            return null;
        }
    }
}
