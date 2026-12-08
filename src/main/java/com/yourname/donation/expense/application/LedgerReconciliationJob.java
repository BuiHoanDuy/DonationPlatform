package com.yourname.donation.expense.application;

import com.yourname.donation.shared.audit.AuditLogService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * Đối soát hằng đêm: raised_amount (số denormalized) phải bằng tổng bút toán DONATION + REFUND của sổ cái.
 * Lệch là dấu hiệu lỗi nghiêm trọng: ghi log ERROR và audit để cảnh báo. (Chỉ đọc chéo hai bảng, không sửa gì.)
 */
@Component
public class LedgerReconciliationJob {

    private static final Logger log = LoggerFactory.getLogger(LedgerReconciliationJob.class);

    public record Mismatch(String campaignPublicId, long raisedAmount, long ledgerAmount) {
    }

    private final JdbcTemplate jdbc;
    private final AuditLogService audit;

    public LedgerReconciliationJob(JdbcTemplate jdbc, AuditLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Scheduled(cron = "0 0 2 * * *")
    @SchedulerLock(name = "ledger-reconciliation", lockAtMostFor = "PT30M")
    public void run() {
        reconcile();
    }

    @Transactional
    public List<Mismatch> reconcile() {
        List<Mismatch> mismatches = jdbc.query("""
                SELECT c.public_id::text AS id, c.raised_amount,
                       COALESCE(SUM(l.amount) FILTER (WHERE l.entry_type IN ('DONATION','REFUND')), 0) AS ledger_in
                FROM campaigns c LEFT JOIN ledger_entries l ON l.campaign_id = c.id
                GROUP BY c.id
                HAVING c.raised_amount <> COALESCE(SUM(l.amount) FILTER (WHERE l.entry_type IN ('DONATION','REFUND')), 0)""",
                (rs, i) -> new Mismatch(rs.getString("id"), rs.getLong("raised_amount"), rs.getLong("ledger_in")));
        for (Mismatch m : mismatches) {
            log.error("LỆCH SỔ CÁI chiến dịch {}: raised_amount={} nhưng sổ cái={}", m.campaignPublicId(), m.raisedAmount(), m.ledgerAmount());
            audit.record(null, "LEDGER_MISMATCH", "CAMPAIGN", m.campaignPublicId(), null,
                    Map.of("raisedAmount", m.raisedAmount(), "ledgerAmount", m.ledgerAmount()));
        }
        return mismatches;
    }
}
