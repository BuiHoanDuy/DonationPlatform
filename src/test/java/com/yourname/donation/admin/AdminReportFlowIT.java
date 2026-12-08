package com.yourname.donation.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.yourname.donation.support.ApiTestBase;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminReportFlowIT extends ApiTestBase {

    private JsonNode summary() throws Exception {
        return body(getJson("/api/v1/admin/dashboard/summary?days=30", adminToken()).andExpect(status().isOk()));
    }

    // ------------------------------------------------------------------ dashboard

    @Test
    void dashboard_isAdminOnly() throws Exception {
        getJson("/api/v1/admin/dashboard/summary", newAccount().token()).andExpect(status().isForbidden());
        getJson("/api/v1/admin/dashboard/summary", null).andExpect(status().isUnauthorized());
    }

    @Test
    void dashboard_reflectsNewDonationsAndTheAdminWorkQueues() throws Exception {
        JsonNode before = summary();
        ActiveCampaign campaign = newActiveCampaign();
        fund(campaign, 250_000);
        OrganizerAccount pendingOrganizer = newPendingOrganizer();
        OrganizerAccount owner = newApprovedOrganizer();
        CampaignRef pendingCampaign = createCampaign(owner.token(), campaignBody("Chờ duyệt dashboard"));
        postJson("/api/v1/campaigns/" + pendingCampaign.publicId() + "/submit", null, owner.token());
        String reporter = newAccount().token();
        postJson("/api/v1/reports", Map.of("targetType", "CAMPAIGN", "targetId", campaign.publicId(), "reason", "SPAM"), reporter);

        JsonNode after = summary();

        assertThat(after.at("/totals/totalRaised").asLong() - before.at("/totals/totalRaised").asLong()).isEqualTo(250_000);
        assertThat(after.at("/totals/donationCount").asLong() - before.at("/totals/donationCount").asLong()).isEqualTo(1);
        assertThat(after.at("/pending/campaignsPendingReview").asLong() - before.at("/pending/campaignsPendingReview").asLong()).isEqualTo(1);
        assertThat(after.at("/pending/organizersPending").asLong() - before.at("/pending/organizersPending").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(after.at("/pending/reportsOpen").asLong() - before.at("/pending/reportsOpen").asLong()).isEqualTo(1);
        assertThat(pendingOrganizer.organizerId()).isNotBlank();
    }

    @Test
    void dashboard_trendCoversEveryDayOfTheWindow_withTodaysDonationsIncluded() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        long todayBefore = trendToday();
        fund(campaign, 120_000);

        JsonNode trend = summary().get("trend");

        assertThat(trend).hasSize(30);                                                  // ngày không có dữ liệu được điền 0
        assertThat(trend.get(29).get("date").asText()).isEqualTo(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).toString());
        assertThat(trendToday() - todayBefore).isEqualTo(120_000);
        getJson("/api/v1/admin/dashboard/summary?days=7", adminToken()).andExpect(jsonPath("$.trend.length()").value(7));
        getJson("/api/v1/admin/dashboard/summary?days=100000", adminToken()).andExpect(jsonPath("$.trend.length()").value(365));
    }

    private long trendToday() throws Exception {
        return summary().get("trend").get(29).get("amount").asLong();
    }

    @Test
    void dashboard_listsTopCampaignsAndCategoryBreakdown() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        fund(campaign, 9_000_000);

        JsonNode summary = summary();

        assertThat(summary.get("topByRaised")).hasSizeLessThanOrEqualTo(5);
        assertThat(summary.get("topByRaised").findValuesAsText("publicId")).contains(campaign.publicId());
        assertThat(summary.get("byCategory").findValuesAsText("category")).contains("Giáo dục");
    }

    // ------------------------------------------------------------------ audit log

    @Test
    void auditLog_recordsAdminDecisionsWithTheActor_andCanBeFiltered() throws Exception {
        String adminToken = adminToken();
        long adminId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, ADMIN_EMAIL);
        OrganizerAccount owner = newApprovedOrganizer();
        CampaignRef ref = createCampaign(owner.token(), campaignBody("Kiểm toán " + System.nanoTime()));
        postJson("/api/v1/campaigns/" + ref.publicId() + "/submit", null, owner.token());
        postJson("/api/v1/admin/campaigns/" + ref.publicId() + "/reject", Map.of("reason", "Thiếu thông tin"), adminToken);
        Account victim = newAccount();
        patchJson("/api/v1/admin/users/" + victim.publicId() + "/status", Map.of("status", "LOCKED"), adminToken);
        postJson("/api/v1/admin/users/" + victim.publicId() + "/roles", Map.of("role", "ORGANIZER"), adminToken);

        getJson("/api/v1/admin/audit-logs?entityId=" + ref.publicId(), adminToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].action").value("CAMPAIGN_REJECTED"))
                .andExpect(jsonPath("$.content[0].actorId").value(adminId))
                .andExpect(jsonPath("$.content[0].newValue.reason").value("Thiếu thông tin"))
                .andExpect(jsonPath("$.content[0].requestId").isNotEmpty());
        getJson("/api/v1/admin/audit-logs?entityType=USER&entityId=" + victim.publicId(), adminToken)
                .andExpect(jsonPath("$.totalElements").value(2));
        getJson("/api/v1/admin/audit-logs?action=ROLE_GRANTED&entityId=" + victim.publicId(), adminToken)
                .andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.content[0].newValue.role").value("ORGANIZER"));
        getJson("/api/v1/admin/audit-logs?size=100000", adminToken).andExpect(jsonPath("$.size").value(100));
        getJson("/api/v1/admin/audit-logs", owner.token()).andExpect(status().isForbidden());
    }

    @Test
    void auditLog_filtersAreParametersNotSql() throws Exception {
        getJson("/api/v1/admin/audit-logs?action=' OR 1=1 --", adminToken())
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
    }

    // ------------------------------------------------------------------ báo cáo xuất file

    @Test
    void statementPdf_isPublicForPublicCampaigns_withVietnameseTextEmbedded() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        fund(campaign, 700_000);
        String title = jdbc.queryForObject("SELECT title FROM campaigns WHERE public_id = ?::uuid", String.class, campaign.publicId());

        byte[] pdf = getJson("/api/v1/campaigns/" + campaign.publicId() + "/reports/statement.pdf", null)
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("application/pdf")))
                .andExpect(header().string("Content-Disposition", containsString("sao-ke-thu-chi.pdf")))
                .andReturn().getResponse().getContentAsByteArray();

        assertThat(new String(pdf, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
        String text = new PdfTextExtractor(new PdfReader(pdf)).getTextFromPage(1);
        assertThat(text).contains("SAO KÊ THU CHI").contains(title).contains("Tổng thu").contains("700.000");     // đủ dấu tiếng Việt
    }

    @Test
    void statementPdf_isHiddenForCampaignsThatAreNotPublic() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        setCampaignStatus(campaign.publicId(), "DRAFT");
        String url = "/api/v1/campaigns/" + campaign.publicId() + "/reports/statement.pdf";

        getJson(url, null).andExpect(status().isNotFound());
        getJson(url, campaign.ownerToken()).andExpect(status().isOk());
    }

    @Test
    void donationsCsv_revealsAnonymousDonorsToTheOrganizerOnly_andNeutralizesFormulas() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        for (var donor : new String[][]{{"=cmd|' /C calc'!A0", "evil@example.com", "true"}, {"Nguyễn Văn A", "a@example.com", "false"}}) {
            JsonNode created = body(postJson("/api/v1/campaigns/" + campaign.publicId() + "/donations",
                    Map.of("amount", 100_000, "anonymous", Boolean.parseBoolean(donor[2]), "donorName", donor[0], "donorEmail", donor[1]))
                    .andExpect(status().isCreated()));
            postJson("/api/v1/payments/mock/simulate", Map.of("ref", created.get("transactionRef").asText(), "success", true));
        }
        String url = "/api/v1/campaigns/" + campaign.publicId() + "/reports/donations.csv";

        getJson(url, campaign.ownerToken())
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.startsWith("﻿Số biên nhận")))
                .andExpect(content().string(containsString("evil@example.com")))                 // chủ chiến dịch truy vết được khoản ẩn danh
                .andExpect(content().string(containsString("\"'=cmd|' /C calc'!A0\"")))         // công thức bị vô hiệu hóa
                .andExpect(content().string(containsString("Nguyễn Văn A")));
        getJson(url, adminToken()).andExpect(status().isOk());
        getJson(url, null).andExpect(status().isForbidden());                                    // công khai không được xem
        getJson(url, newAccount().token()).andExpect(status().isForbidden());
    }
}
