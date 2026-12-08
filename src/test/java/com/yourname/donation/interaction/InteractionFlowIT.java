package com.yourname.donation.interaction;

import com.fasterxml.jackson.databind.JsonNode;
import com.yourname.donation.support.ApiTestBase;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InteractionFlowIT extends ApiTestBase {

    private String commentsUrl(ActiveCampaign c) {
        return "/api/v1/campaigns/" + c.publicId() + "/comments";
    }

    private long comment(ActiveCampaign c, Account who, String text) throws Exception {
        return body(postJson(commentsUrl(c), Map.of("content", text), who.token()).andExpect(status().isCreated())).get("id").asLong();
    }

    // ------------------------------------------------------------------ bình luận

    @Test
    void comment_anyMemberCanComment_repliesAreOneLevel_publicCanRead() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        Account author = newAccount();
        long root = comment(c, author, "Chúc chiến dịch thành công!");

        postJson(commentsUrl(c), Map.of("content", "Cảm ơn bạn", "parentId", root), c.ownerToken()).andExpect(status().isCreated());
        long reply = body(getJson(commentsUrl(c), null)).get("content").get(0).get("replies").get(0).get("id").asLong();
        postJson(commentsUrl(c), Map.of("content", "Trả lời lồng nhau", "parentId", reply), author.token())
                .andExpect(status().isBadRequest());                                    // chỉ một cấp

        getJson(commentsUrl(c), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].content").value("Chúc chiến dịch thành công!"))
                .andExpect(jsonPath("$.content[0].replies.length()").value(1));
        postJson(commentsUrl(c), Map.of("content", "Khách"), null).andExpect(status().isUnauthorized());
    }

    @Test
    void comment_rejectsHtmlBlankAndForeignParents_andHiddenCampaignsAreInvisible() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        ActiveCampaign other = newActiveCampaign();
        Account user = newAccount();
        long foreignParent = comment(other, newAccount(), "Ở chiến dịch khác");

        postJson(commentsUrl(c), Map.of("content", "<script>alert(1)</script>"), user.token()).andExpect(status().isBadRequest());
        postJson(commentsUrl(c), Map.of("content", "   "), user.token()).andExpect(status().isBadRequest());
        postJson(commentsUrl(c), Map.of("content", "x", "parentId", foreignParent), user.token()).andExpect(status().isNotFound());

        setCampaignStatus(c.publicId(), "DRAFT");
        postJson(commentsUrl(c), Map.of("content", "x"), user.token()).andExpect(status().isNotFound());
        getJson(commentsUrl(c), null).andExpect(status().isNotFound());
    }

    @Test
    void comment_sixthWithinAMinute_isRateLimited() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        Account spammer = newAccount();
        for (int i = 0; i < 5; i++) {
            comment(c, spammer, "Bình luận số " + i);
        }

        postJson(commentsUrl(c), Map.of("content", "Bình luận thứ sáu"), spammer.token())
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        comment(c, newAccount(), "Người khác vẫn bình luận được");                       // giới hạn theo từng người
    }

    @Test
    void comment_onlyTheAuthorEditsOrDeletes_deletedOnesDisappear() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        Account author = newAccount();
        long id = comment(c, author, "Nội dung gốc");

        putJson("/api/v1/comments/" + id, Map.of("content", "Của người khác"), newAccount().token()).andExpect(status().isNotFound());
        putJson("/api/v1/comments/" + id, Map.of("content", "Đã sửa"), author.token())
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").value("Đã sửa"));
        deleteJson("/api/v1/comments/" + id, newAccount().token()).andExpect(status().isNotFound());
        deleteJson("/api/v1/comments/" + id, author.token()).andExpect(status().isNoContent());

        getJson(commentsUrl(c), null).andExpect(jsonPath("$.totalElements").value(0));
        putJson("/api/v1/comments/" + id, Map.of("content", "Sửa sau khi xóa"), author.token()).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ báo cáo vi phạm

    @Test
    void report_oncePerPersonPerTarget_withAValidReason() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        Account reporter = newAccount();
        var body = Map.<String, Object>of("targetType", "CAMPAIGN", "targetId", c.publicId(), "reason", "FRAUD", "description", "Có dấu hiệu lừa đảo");

        postJson("/api/v1/reports", body, reporter.token()).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("OPEN"));
        postJson("/api/v1/reports", body, reporter.token()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
        postJson("/api/v1/reports", Map.of("targetType", "CAMPAIGN", "targetId", c.publicId(), "reason", "KHONG_HOP_LE"), newAccount().token())
                .andExpect(status().isBadRequest());
        postJson("/api/v1/reports", Map.of("targetType", "CAMPAIGN", "targetId", "khong-phai-uuid", "reason", "SPAM"), newAccount().token())
                .andExpect(status().isBadRequest());
        postJson("/api/v1/reports", body, null).andExpect(status().isUnauthorized());
    }

    @Test
    void report_fiveDifferentPeopleFlagACampaign_butTheSamePersonFiveTimesDoesNot() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        var body = Map.<String, Object>of("targetType", "CAMPAIGN", "targetId", c.publicId(), "reason", "SPAM");
        Account repeat = newAccount();
        postJson("/api/v1/reports", body, repeat.token());
        for (int i = 0; i < 4; i++) {
            postJson("/api/v1/reports", body, repeat.token()).andExpect(status().isConflict());     // cùng người: bị chặn
        }
        assertThat(flagged(c)).isZero();

        List<Account> others = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            others.add(newAccount());
        }
        for (int i = 0; i < 3; i++) {
            postJson("/api/v1/reports", body, others.get(i).token()).andExpect(status().isCreated());
        }
        assertThat(flagged(c)).isZero();                                                             // mới 4 người
        postJson("/api/v1/reports", body, others.get(3).token()).andExpect(status().isCreated());     // người thứ 5
        assertThat(flagged(c)).isEqualTo(1);
        assertThat(events.stream(InteractionEvents.CampaignAutoFlaggedEvent.class))
                .anyMatch(e -> e.campaignPublicId().toString().equals(c.publicId()) && e.reportCount() == 5);
    }

    private int flagged(ActiveCampaign c) {
        return jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'CAMPAIGN_AUTO_FLAGGED' AND entity_id = ?",
                Integer.class, c.publicId());
    }

    @Test
    void admin_hidesAReportedComment_whichShowsAPlaceholderAndKeepsTheOriginalText() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        long id = comment(c, newAccount(), "Nội dung vi phạm");
        long reportId = body(postJson("/api/v1/reports", Map.of("targetType", "COMMENT", "targetId", String.valueOf(id), "reason", "INAPPROPRIATE"),
                newAccount().token()).andExpect(status().isCreated())).get("id").asLong();

        patchJson("/api/v1/admin/reports/" + reportId, Map.of("action", "HIDE_COMMENT", "note", "Vi phạm"), newAccount().token())
                .andExpect(status().isForbidden());
        patchJson("/api/v1/admin/reports/" + reportId, Map.of("action", "SUSPEND_CAMPAIGN", "note", "Sai loại"), adminToken())
                .andExpect(status().isBadRequest());                                             // hành động không khớp loại đối tượng
        patchJson("/api/v1/admin/reports/" + reportId, Map.of("action", "HIDE_COMMENT", "note", " "), adminToken())
                .andExpect(status().isBadRequest());
        patchJson("/api/v1/admin/reports/" + reportId, Map.of("action", "HIDE_COMMENT", "note", "Vi phạm tiêu chuẩn cộng đồng"), adminToken())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RESOLVED"));
        patchJson("/api/v1/admin/reports/" + reportId, Map.of("action", "DISMISS", "note", "Xử lý lại"), adminToken())
                .andExpect(status().isConflict());

        getJson(commentsUrl(c), null)
                .andExpect(jsonPath("$.content[0].content").value("Bình luận đã bị ẩn bởi quản trị viên"))
                .andExpect(jsonPath("$.content[0].hidden").value(true));
        assertThat(jdbc.queryForObject("SELECT content FROM comments WHERE id = ?", String.class, id)).isEqualTo("Nội dung vi phạm");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'COMMENT_HIDDEN' AND entity_id = ?",
                Integer.class, String.valueOf(id))).isEqualTo(1);
    }

    @Test
    void admin_canSuspendAReportedCampaign_orDismissTheReport_andSeesTheOpenQueue() throws Exception {
        ActiveCampaign suspect = newActiveCampaign();
        ActiveCampaign fine = newActiveCampaign();
        long suspectReport = body(postJson("/api/v1/reports", Map.of("targetType", "CAMPAIGN", "targetId", suspect.publicId(), "reason", "FRAUD"),
                newAccount().token())).get("id").asLong();
        long fineReport = body(postJson("/api/v1/reports", Map.of("targetType", "CAMPAIGN", "targetId", fine.publicId(), "reason", "SPAM"),
                newAccount().token())).get("id").asLong();

        JsonNode queue = body(getJson("/api/v1/admin/reports?status=OPEN&size=100", adminToken()).andExpect(status().isOk()));
        assertThat(queue.get("content").findValuesAsText("id")).contains(String.valueOf(suspectReport), String.valueOf(fineReport));

        patchJson("/api/v1/admin/reports/" + suspectReport, Map.of("action", "SUSPEND_CAMPAIGN", "note", "Lừa đảo đã xác minh"), adminToken())
                .andExpect(status().isOk());
        patchJson("/api/v1/admin/reports/" + fineReport, Map.of("action", "DISMISS", "note", "Không có vi phạm"), adminToken())
                .andExpect(jsonPath("$.status").value("DISMISSED"));

        assertThat(jdbc.queryForObject("SELECT status FROM campaigns WHERE public_id = ?::uuid", String.class, suspect.publicId())).isEqualTo("SUSPENDED");
        assertThat(jdbc.queryForObject("SELECT status FROM campaigns WHERE public_id = ?::uuid", String.class, fine.publicId())).isEqualTo("ACTIVE");
        postJson("/api/v1/campaigns/" + suspect.publicId() + "/donations", Map.of("amount", 50_000, "donorName", "A", "donorEmail", "a@x.com"))
                .andExpect(status().isConflict());                                              // bị đình chỉ: không nhận quyên góp
        getJson("/api/v1/admin/reports", newAccount().token()).andExpect(status().isForbidden());
    }
}
