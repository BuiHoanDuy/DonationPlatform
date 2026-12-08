package com.yourname.donation.report.application;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.yourname.donation.campaign.CampaignApi;
import com.yourname.donation.campaign.CampaignInfo;
import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.NumberFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** RP-01/RP-04: sao kê thu chi của chiến dịch dạng PDF (phông Noto Sans nhúng sẵn để hiển thị đủ dấu tiếng Việt). */
@Component
public class StatementPdfGenerator extends AbstractReportGenerator<StatementPdfGenerator.Statement> {

    private static final int MAX_LEDGER_ROWS = 1000;
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    public record LedgerLine(String type, long amount, String description, java.time.Instant createdAt) {
    }

    public record ExpenseLine(String category, String title, long amount, java.time.LocalDate date) {
    }

    public record Statement(CampaignInfo campaign, String organizerName, long totalIn, long totalOut, long balance,
                            List<LedgerLine> ledger, List<ExpenseLine> expenses) {
    }

    private final CampaignApi campaigns;
    private final JdbcTemplate jdbc;
    private final byte[] fontBytes;

    public StatementPdfGenerator(CampaignApi campaigns, JdbcTemplate jdbc) throws IOException {
        this.campaigns = campaigns;
        this.jdbc = jdbc;
        try (InputStream in = new ClassPathResource("fonts/NotoSans-Regular.ttf").getInputStream()) {
            this.fontBytes = in.readAllBytes();
        }
    }

    @Override
    @Transactional(readOnly = true)
    protected Statement fetch(UUID campaignPublicId, AuthPrincipal viewer) {
        CampaignInfo campaign = campaigns.findByPublicId(campaignPublicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        boolean privileged = viewer != null && (viewer.hasRole("ADMIN") || viewer.userId() == campaign.organizerUserId());
        if (!campaign.status().isPubliclyVisible() && !privileged) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        String organizer = jdbc.queryForObject("SELECT organization_name FROM organizer_profiles WHERE id = ?", String.class, campaign.organizerId());
        long in = scalar("SELECT coalesce(sum(amount),0) FROM ledger_entries WHERE campaign_id = ? AND amount > 0", campaign.id());
        long out = -scalar("SELECT coalesce(sum(amount),0) FROM ledger_entries WHERE campaign_id = ? AND amount < 0", campaign.id());
        List<LedgerLine> ledger = jdbc.query("SELECT entry_type, amount, description, created_at FROM ledger_entries "
                        + "WHERE campaign_id = ? ORDER BY created_at, id LIMIT " + MAX_LEDGER_ROWS,
                (rs, i) -> new LedgerLine(rs.getString("entry_type"), rs.getLong("amount"), rs.getString("description"),
                        rs.getTimestamp("created_at").toInstant()), campaign.id());
        List<ExpenseLine> expenses = jdbc.query("SELECT category, title, amount, expense_date FROM expenses "
                        + "WHERE campaign_id = ? AND status = 'APPROVED' ORDER BY expense_date, id",
                (rs, i) -> new ExpenseLine(rs.getString("category"), rs.getString("title"), rs.getLong("amount"),
                        rs.getDate("expense_date").toLocalDate()), campaign.id());
        return new Statement(campaign, organizer, in, out, in - out, ledger, expenses);
    }

    @Override
    protected byte[] render(Statement s) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            BaseFont base = BaseFont.createFont("NotoSans-Regular.ttf", BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, fontBytes, null);
            Font title = new Font(base, 16);
            Font heading = new Font(base, 12);
            Font normal = new Font(base, 9);
            Document document = new Document(PageSize.A4, 36, 36, 36, 36);
            PdfWriter.getInstance(document, out);
            document.open();
            document.add(new Paragraph("SAO KÊ THU CHI", title));
            document.add(new Paragraph(s.campaign().title(), heading));
            document.add(new Paragraph("Người tổ chức: " + s.organizerName() + "  |  Trạng thái: " + s.campaign().status(), normal));
            document.add(new Paragraph(" "));
            document.add(new Paragraph("Tổng thu: " + vnd(s.totalIn()) + "    Tổng chi/hoàn: " + vnd(s.totalOut())
                    + "    Số dư: " + vnd(s.balance()), heading));
            document.add(new Paragraph(" "));
            document.add(new Paragraph("Các khoản chi đã duyệt", heading));
            PdfPTable expenses = table(new String[]{"Ngày", "Hạng mục", "Nội dung", "Số tiền"}, new float[]{2, 2, 5, 3}, base);
            s.expenses().forEach(e -> row(expenses, normal, e.date().toString(), e.category(), e.title(), vnd(e.amount())));
            document.add(expenses);
            document.add(new Paragraph(" "));
            document.add(new Paragraph("Sổ cái (chỉ thêm, không sửa)", heading));
            PdfPTable ledger = table(new String[]{"Thời gian", "Loại", "Diễn giải", "Số tiền"}, new float[]{3, 2, 5, 3}, base);
            s.ledger().forEach(l -> row(ledger, normal, DATE_TIME.format(l.createdAt()), l.type(),
                    l.description() == null ? "" : l.description(), vnd(l.amount())));
            document.add(ledger);
            document.close();
            return out.toByteArray();
        } catch (DocumentException | IOException e) {
            throw new IllegalStateException("Không tạo được file PDF", e);
        }
    }

    @Override
    public String contentType() {
        return "application/pdf";
    }

    @Override
    public String fileName() {
        return "sao-ke-thu-chi.pdf";
    }

    private static PdfPTable table(String[] headers, float[] widths, BaseFont base) throws DocumentException {
        PdfPTable table = new PdfPTable(widths.length);
        table.setWidthPercentage(100);
        table.setWidths(widths);
        Font bold = new Font(base, 9, Font.BOLD);
        for (String header : headers) {
            PdfPCell cell = new PdfPCell(new Phrase(header, bold));
            cell.setBackgroundColor(new java.awt.Color(230, 230, 230));
            table.addCell(cell);
        }
        table.setHeaderRows(1);
        return table;
    }

    private static void row(PdfPTable table, Font font, String... cells) {
        for (int i = 0; i < cells.length; i++) {
            PdfPCell cell = new PdfPCell(new Phrase(cells[i], font));
            if (i == cells.length - 1) {
                cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
            }
            table.addCell(cell);
        }
    }

    private long scalar(String sql, long campaignId) {
        Long value = jdbc.queryForObject(sql, Long.class, campaignId);
        return value == null ? 0 : value;
    }

    private static String vnd(long amount) {
        return NumberFormat.getInstance(Locale.of("vi", "VN")).format(amount) + " ₫";
    }
}
