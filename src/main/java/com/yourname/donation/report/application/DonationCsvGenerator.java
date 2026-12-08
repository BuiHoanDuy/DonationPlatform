package com.yourname.donation.report.application;

import com.yourname.donation.campaign.CampaignApi;
import com.yourname.donation.campaign.CampaignInfo;
import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * RP-02: danh sách quyên góp thành công dạng CSV cho chủ chiến dịch/Admin. Khác với danh sách công khai, bản này có tên và
 * email thật của khoản "ẩn danh" (BR-DN-6: người tổ chức/Admin vẫn truy vết được). Ô bắt đầu bằng = + - @ bị vô hiệu hóa.
 */
@Component
public class DonationCsvGenerator extends AbstractReportGenerator<DonationCsvGenerator.Data> {

    public record Row(String receiptNo, String donorName, String donorEmail, boolean anonymous, long amount, String method,
                      String paidAt, String message) {
    }

    public record Data(CampaignInfo campaign, List<Row> rows) {
    }

    private final CampaignApi campaigns;
    private final JdbcTemplate jdbc;

    public DonationCsvGenerator(CampaignApi campaigns, JdbcTemplate jdbc) {
        this.campaigns = campaigns;
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    protected Data fetch(UUID campaignPublicId, AuthPrincipal viewer) {
        CampaignInfo campaign = campaigns.findByPublicId(campaignPublicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        boolean privileged = viewer != null && (viewer.hasRole("ADMIN") || viewer.userId() == campaign.organizerUserId());
        if (!privileged) {
            throw new BusinessException(campaign.status().isPubliclyVisible() ? ErrorCode.FORBIDDEN : ErrorCode.NOT_FOUND);
        }
        List<Row> rows = jdbc.query("""
                SELECT receipt_no, donor_name, donor_email, is_anonymous, amount, payment_method, paid_at::text AS paid_at, message
                FROM donations WHERE campaign_id = ? AND status = 'SUCCESS' ORDER BY paid_at, id""",
                (rs, i) -> new Row(rs.getString("receipt_no"), rs.getString("donor_name"), rs.getString("donor_email"),
                        rs.getBoolean("is_anonymous"), rs.getLong("amount"), rs.getString("payment_method"),
                        rs.getString("paid_at"), rs.getString("message")), campaign.id());
        return new Data(campaign, rows);
    }

    @Override
    protected byte[] render(Data data) {
        StringBuilder csv = new StringBuilder("﻿Số biên nhận,Họ tên,Email,Ẩn danh,Số tiền (VND),Phương thức,Thời điểm thanh toán,Lời nhắn\n");
        for (Row r : data.rows()) {
            csv.append(cell(r.receiptNo())).append(',').append(cell(r.donorName())).append(',').append(cell(r.donorEmail()))
                    .append(',').append(r.anonymous() ? "Có" : "Không").append(',').append(r.amount()).append(',')
                    .append(cell(r.method())).append(',').append(cell(r.paidAt())).append(',').append(cell(r.message())).append('\n');
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public String contentType() {
        return "text/csv; charset=UTF-8";
    }

    @Override
    public String fileName() {
        return "danh-sach-quyen-gop.csv";
    }

    static String cell(String value) {
        if (value == null) {
            return "";
        }
        String safe = value.replace("\"", "\"\"");
        if (!safe.isEmpty() && Set.of('=', '+', '-', '@', '\t', '\r').contains(safe.charAt(0))) {
            safe = "'" + safe;
        }
        return "\"" + safe + "\"";
    }
}
