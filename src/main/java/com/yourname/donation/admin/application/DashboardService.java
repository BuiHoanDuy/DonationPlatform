package com.yourname.donation.admin.application;

import com.yourname.donation.shared.util.BusinessCalendar;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Bảng điều khiển Admin (spec §3.10). Đây là mô hình ĐỌC (CQRS nhẹ): truy vấn tổng hợp trực tiếp bằng SQL chỉ đọc
 * trên nhiều bảng, không đi qua các service ghi của từng module và không sửa dữ liệu.
 */
@Service
@Transactional(readOnly = true)
public class DashboardService {

    public record Totals(long totalRaised, long donationCount, long usersTotal, long volunteersApproved,
                         Map<String, Long> campaignsByStatus) {
    }

    public record TrendPoint(LocalDate date, long amount, long donations) {
    }

    public record CategoryStat(String category, long campaigns, long raised) {
    }

    public record TopCampaign(UUID publicId, String title, long raised, long donationCount) {
    }

    public record Pending(long campaignsPendingReview, long organizersPending, long expensesPendingApproval,
                          long reportsOpen, long disbursementsRequested) {
    }

    public record Summary(Totals totals, List<TrendPoint> trend, List<CategoryStat> byCategory,
                          List<TopCampaign> topByRaised, List<TopCampaign> topBySupporters, Pending pending) {
    }

    private final JdbcTemplate jdbc;
    private final BusinessCalendar calendar;

    public DashboardService(JdbcTemplate jdbc, BusinessCalendar calendar) {
        this.jdbc = jdbc;
        this.calendar = calendar;
    }

    public Summary summary(int days) {
        int window = Math.min(Math.max(days, 1), 365);
        return new Summary(totals(), trend(window), byCategory(), top("raised_amount"), top("donation_count"), pending());
    }

    private Totals totals() {
        Map<String, Long> byStatus = new LinkedHashMap<>();
        jdbc.query("SELECT status, count(*) AS n FROM campaigns WHERE deleted_at IS NULL GROUP BY status ORDER BY status",
                rs -> {
                    byStatus.put(rs.getString("status"), rs.getLong("n"));
                });
        return new Totals(
                count("SELECT coalesce(sum(raised_amount), 0) FROM campaigns WHERE deleted_at IS NULL"),
                count("SELECT count(*) FROM donations WHERE status = 'SUCCESS'"),
                count("SELECT count(*) FROM users WHERE status <> 'DELETED'"),
                count("SELECT count(*) FROM volunteer_registrations WHERE status IN ('APPROVED', 'ATTENDED')"),
                byStatus);
    }

    /** Quyên góp thành công theo ngày (giờ Việt Nam), ngày không có dữ liệu được điền 0 để biểu đồ liền mạch. */
    private List<TrendPoint> trend(int days) {
        LocalDate today = calendar.today();
        Map<LocalDate, long[]> byDay = new LinkedHashMap<>();
        jdbc.query("""
                SELECT (paid_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS day, sum(amount) AS amount, count(*) AS n
                FROM donations WHERE status = 'SUCCESS' AND paid_at >= now() - make_interval(days => ?)
                GROUP BY day""", rs -> {
            byDay.put(rs.getDate("day").toLocalDate(), new long[]{rs.getLong("amount"), rs.getLong("n")});
        }, days + 1);
        List<TrendPoint> points = new ArrayList<>();
        for (int i = days - 1; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            long[] value = byDay.getOrDefault(date, new long[]{0, 0});
            points.add(new TrendPoint(date, value[0], value[1]));
        }
        return points;
    }

    private List<CategoryStat> byCategory() {
        return jdbc.query("""
                SELECT cat.name, count(c.id) AS campaigns, coalesce(sum(c.raised_amount), 0) AS raised
                FROM categories cat LEFT JOIN campaigns c ON c.category_id = cat.id AND c.deleted_at IS NULL
                GROUP BY cat.id, cat.name, cat.sort_order ORDER BY raised DESC, cat.sort_order""",
                (rs, i) -> new CategoryStat(rs.getString("name"), rs.getLong("campaigns"), rs.getLong("raised")));
    }

    /** column chỉ nhận hai giá trị cố định do code truyền vào, không bao giờ từ người dùng. */
    private List<TopCampaign> top(String column) {
        return jdbc.query("SELECT public_id, title, raised_amount, donation_count FROM campaigns "
                        + "WHERE deleted_at IS NULL AND status IN ('ACTIVE','PAUSED','ENDED','CLOSED') ORDER BY " + column + " DESC, id DESC LIMIT 5",
                (rs, i) -> new TopCampaign(rs.getObject("public_id", UUID.class), rs.getString("title"),
                        rs.getLong("raised_amount"), rs.getLong("donation_count")));
    }

    private Pending pending() {
        return new Pending(
                count("SELECT count(*) FROM campaigns WHERE status = 'PENDING_REVIEW' AND deleted_at IS NULL"),
                count("SELECT count(*) FROM organizer_profiles WHERE status = 'PENDING'"),
                count("SELECT count(*) FROM expenses WHERE status = 'PENDING_APPROVAL'"),
                count("SELECT count(*) FROM reports WHERE status = 'OPEN'"),
                count("SELECT count(*) FROM disbursements WHERE status = 'REQUESTED'"));
    }

    private long count(String sql) {
        Long value = jdbc.queryForObject(sql, Long.class);
        return value == null ? 0 : value;
    }
}
