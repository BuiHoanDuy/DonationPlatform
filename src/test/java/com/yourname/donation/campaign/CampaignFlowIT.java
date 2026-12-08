package com.yourname.donation.campaign;

import com.fasterxml.jackson.databind.JsonNode;
import com.yourname.donation.campaign.application.CampaignLifecycleService;
import com.yourname.donation.support.ApiTestBase;
import com.yourname.donation.support.TestFiles;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CampaignFlowIT extends ApiTestBase {

    @Autowired
    CampaignLifecycleService lifecycle;

    private String token() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private String url(String publicId, String action) {
        return "/api/v1/campaigns/" + publicId + "/" + action;
    }

    private String adminUrl(String publicId, String action) {
        return "/api/v1/admin/campaigns/" + publicId + "/" + action;
    }

    // ------------------------------------------------------------------ tạo (CP-01, BR-CP-1..3, BR-ID-3)

    @Test
    void create_asApprovedOrganizerWithVerifiedEmail_returns201DraftWithSlug() throws Exception {
        OrganizerAccount organizer = newApprovedOrganizer();

        postJson("/api/v1/campaigns", campaignBody("Xây trường tiểu học Đồng Văn"), organizer.token())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.slug").value(org.hamcrest.Matchers.matchesPattern("^xay-truong-tieu-hoc-dong-van-[a-z0-9]{6}$")))
                .andExpect(jsonPath("$.raisedAmount").value(0))
                .andExpect(jsonPath("$.categoryName").value("Giáo dục"))
                .andExpect(jsonPath("$.organizerName").isNotEmpty());
    }

    @Test
    void create_sameTitleTwice_getsDifferentSlugs() throws Exception {
        OrganizerAccount organizer = newApprovedOrganizer();
        CampaignRef a = createCampaign(organizer.token(), campaignBody("Trùng tiêu đề"));
        CampaignRef b = createCampaign(organizer.token(), campaignBody("Trùng tiêu đề"));
        assertThat(a.slug()).isNotEqualTo(b.slug());
    }

    @Test
    void create_requiresAnApprovedOrganizer_notJustAnyUserOrAPendingOne() throws Exception {
        Account user = newAccount();
        postJson("/api/v1/campaigns", campaignBody("X"), user.token())
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ORGANIZER_NOT_APPROVED"));
        OrganizerAccount pending = newPendingOrganizer();
        verifyEmailInDb(pending.account().email());
        postJson("/api/v1/campaigns", campaignBody("X"), pending.token()).andExpect(status().isForbidden());
        postJson("/api/v1/campaigns", campaignBody("X"), null).andExpect(status().isUnauthorized());
    }

    @Test
    void create_withoutVerifiedEmail_isRejected() throws Exception {
        OrganizerAccount organizer = newPendingOrganizer();
        postJson("/api/v1/admin/organizers/" + organizer.organizerId() + "/approve", null, adminToken()).andExpect(status().isOk());

        postJson("/api/v1/campaigns", campaignBody("X"), organizer.token())
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));
    }

    @Test
    void create_suspendedOrganizer_cannotCreateCampaigns() throws Exception {
        OrganizerAccount organizer = newApprovedOrganizer();
        postJson("/api/v1/admin/organizers/" + organizer.organizerId() + "/suspend", null, adminToken()).andExpect(status().isOk());

        postJson("/api/v1/campaigns", campaignBody("X"), organizer.token()).andExpect(status().isForbidden());
    }

    @Test
    void create_invalidBusinessRules_returnSpecificCodes() throws Exception {
        String token = newApprovedOrganizer().token();

        var endBeforeStart = campaignBody("A");
        endBeforeStart.put("endDate", "2035-02-01");
        postJson("/api/v1/campaigns", endBeforeStart, token)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_CAMPAIGN_SCHEDULE"));

        var tooLong = campaignBody("B");
        tooLong.put("endDate", "2035-09-01");
        postJson("/api/v1/campaigns", tooLong, token).andExpect(jsonPath("$.code").value("INVALID_CAMPAIGN_SCHEDULE"));

        var lowGoal = campaignBody("C");
        lowGoal.put("goalAmount", 999_999);
        postJson("/api/v1/campaigns", lowGoal, token).andExpect(jsonPath("$.code").value("GOAL_TOO_LOW"));

        var badCategory = campaignBody("D");
        badCategory.put("categoryId", 987654321);
        postJson("/api/v1/campaigns", badCategory, token).andExpect(status().isBadRequest());
    }

    @Test
    void create_invalidFields_returnFieldErrors_andHtmlInTitleIsRejected() throws Exception {
        String token = newApprovedOrganizer().token();
        var body = campaignBody("<script>alert(1)</script>");
        body.remove("startDate");
        body.put("shortDescription", " ");

        postJson("/api/v1/campaigns", body, token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem("title")))
                .andExpect(jsonPath("$.errors[*].field", hasItem("startDate")))
                .andExpect(jsonPath("$.errors[*].field", hasItem("shortDescription")));
    }

    @Test
    void create_sanitizesTheRichTextDescription() throws Exception {
        String token = newApprovedOrganizer().token();
        var body = campaignBody("Làm sạch HTML");
        body.put("description", "<p onclick=\"x()\">Xin chào</p><script>alert(1)</script><a href=\"javascript:alert(1)\">bấm</a>");

        JsonNode created = body(postJson("/api/v1/campaigns", body, token).andExpect(status().isCreated()));

        String description = created.get("description").asText();
        assertThat(description).contains("Xin chào").doesNotContain("script", "onclick", "javascript:");
    }

    @Test
    void create_coverMustBeTheOwnersCoverFile() throws Exception {
        OrganizerAccount organizer = newApprovedOrganizer();
        Account other = newAccount();
        String mine = uploadOk(organizer.token(), TestFiles.png(), "CAMPAIGN_COVER");
        String others = uploadOk(other.token(), TestFiles.png(), "CAMPAIGN_COVER");
        String wrongType = uploadOk(organizer.token(), TestFiles.png(), "AVATAR");

        var ok = campaignBody("Có ảnh bìa");
        ok.put("coverFileId", mine);
        postJson("/api/v1/campaigns", ok, organizer.token()).andExpect(status().isCreated())
                .andExpect(jsonPath("$.coverFileId").value(mine));
        var stolen = campaignBody("Ảnh của người khác");
        stolen.put("coverFileId", others);
        postJson("/api/v1/campaigns", stolen, organizer.token()).andExpect(status().isNotFound());
        var wrong = campaignBody("Sai loại ảnh");
        wrong.put("coverFileId", wrongType);
        postJson("/api/v1/campaigns", wrong, organizer.token()).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ sửa / quyền sở hữu (BR-CP-4, BR-CP-5)

    @Test
    void update_byAnotherOrganizer_isForbiddenForPublicCampaigns_andNotFoundForDrafts() throws Exception {
        OrganizerAccount owner = newApprovedOrganizer();
        OrganizerAccount intruder = newApprovedOrganizer();
        CampaignRef draft = createCampaign(owner.token(), campaignBody("Của chủ"));

        putJson("/api/v1/campaigns/" + draft.publicId(), campaignBody("Bị sửa"), intruder.token())
                .andExpect(status().isNotFound());                    // nháp: không lộ sự tồn tại

        postJson(url(draft.publicId(), "submit"), null, owner.token());
        postJson(adminUrl(draft.publicId(), "approve"), null, adminToken());
        putJson("/api/v1/campaigns/" + draft.publicId(), campaignBody("Bị sửa"), intruder.token())
                .andExpect(status().isForbidden());                   // đã công khai: 403
        postJson(url(draft.publicId(), "pause"), null, intruder.token()).andExpect(status().isForbidden());
    }

    @Test
    void update_draftChangesEverything_butPendingReviewIsLocked() throws Exception {
        OrganizerAccount owner = newApprovedOrganizer();
        CampaignRef ref = createCampaign(owner.token(), campaignBody("Tên cũ"));

        putJson("/api/v1/campaigns/" + ref.publicId(), campaignBody("Tên mới"), owner.token())
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Tên mới"));

        postJson(url(ref.publicId(), "submit"), null, owner.token()).andExpect(status().isOk());
        putJson("/api/v1/campaigns/" + ref.publicId(), campaignBody("Tên khác nữa"), owner.token())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CAMPAIGN_NOT_EDITABLE"));
    }

    @Test
    void update_activeCampaign_cannotLowerGoalBelowRaised_andCannotChangeTitleOrDates() throws Exception {
        ActiveCampaign active = newActiveCampaign();
        jdbc.update("UPDATE campaigns SET raised_amount = 3000000 WHERE public_id = ?::uuid", active.publicId());
        JsonNode current = body(getJson("/api/v1/campaigns/" + active.slug(), active.ownerToken()));

        var lower = campaignBody(current.get("title").asText());
        lower.put("goalAmount", 2_000_000);
        putJson("/api/v1/campaigns/" + active.publicId(), lower, active.ownerToken())
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GOAL_BELOW_RAISED"));

        var rename = campaignBody("Đổi tên khi đang chạy");
        putJson("/api/v1/campaigns/" + active.publicId(), rename, active.ownerToken())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CAMPAIGN_NOT_EDITABLE"));

        var raiseGoal = campaignBody(current.get("title").asText());
        raiseGoal.put("goalAmount", 8_000_000);
        raiseGoal.put("description", "<p>Mô tả cập nhật</p>");
        putJson("/api/v1/campaigns/" + active.publicId(), raiseGoal, active.ownerToken())
                .andExpect(status().isOk()).andExpect(jsonPath("$.goalAmount").value(8_000_000));
    }

    // ------------------------------------------------------------------ duyệt (CP-04)

    @Test
    void review_fullFlow_submitApproveActivatePauseResumeClose() throws Exception {
        OrganizerAccount owner = newApprovedOrganizer();
        CampaignRef ref = createCampaign(owner.token(), campaignBody("Luồng đầy đủ " + token()));

        postJson(url(ref.publicId(), "submit"), null, owner.token()).andExpect(jsonPath("$.status").value("PENDING_REVIEW"));
        postJson(adminUrl(ref.publicId(), "approve"), null, adminToken()).andExpect(jsonPath("$.status").value("APPROVED"));
        setCampaignStatus(ref.publicId(), "ACTIVE");
        postJson(url(ref.publicId(), "pause"), null, owner.token()).andExpect(jsonPath("$.status").value("PAUSED"));
        postJson(url(ref.publicId(), "resume"), null, owner.token()).andExpect(jsonPath("$.status").value("ACTIVE"));
        postJson(url(ref.publicId(), "close"), null, owner.token())
                .andExpect(jsonPath("$.status").value("ENDED"))
                .andExpect(jsonPath("$.reportDeadline").isNotEmpty());
        postJson(url(ref.publicId(), "resume"), null, owner.token())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
    }

    @Test
    void review_rejectNeedsAReason_thenOwnerFixesAndResubmits_historyIsKept() throws Exception {
        OrganizerAccount owner = newApprovedOrganizer();
        CampaignRef ref = createCampaign(owner.token(), campaignBody("Bị từ chối " + token()));
        postJson(url(ref.publicId(), "submit"), null, owner.token());

        postJson(adminUrl(ref.publicId(), "reject"), Map.of("reason", " "), adminToken()).andExpect(status().isBadRequest());
        postJson(adminUrl(ref.publicId(), "reject"), Map.of("reason", "Thiếu thông tin người thụ hưởng"), adminToken())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        getJson("/api/v1/organizers/me/campaigns", owner.token())
                .andExpect(jsonPath("$.content[0].lastReview.comment").value("Thiếu thông tin người thụ hưởng"));

        putJson("/api/v1/campaigns/" + ref.publicId(), campaignBody("Đã bổ sung"), owner.token())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DRAFT"));
        postJson(url(ref.publicId(), "submit"), null, owner.token()).andExpect(status().isOk());
        postJson(adminUrl(ref.publicId(), "approve"), null, adminToken()).andExpect(status().isOk());

        Integer reviews = jdbc.queryForObject(
                "SELECT count(*) FROM campaign_reviews r JOIN campaigns c ON c.id = r.campaign_id WHERE c.public_id = ?::uuid",
                Integer.class, ref.publicId());
        assertThat(reviews).isEqualTo(2);
    }

    @Test
    void review_requestChanges_sendsItBackToDraft_withTheComment() throws Exception {
        OrganizerAccount owner = newApprovedOrganizer();
        CampaignRef ref = createCampaign(owner.token(), campaignBody("Cần chỉnh " + token()));
        postJson(url(ref.publicId(), "submit"), null, owner.token());

        postJson(adminUrl(ref.publicId(), "request-changes"), Map.of("reason", "Bổ sung ảnh bìa"), adminToken())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.lastReview.decision").value("CHANGES_REQUESTED"));
    }

    @Test
    void review_onlyAdminsMayReview_andInvalidStatesAreRejected() throws Exception {
        OrganizerAccount owner = newApprovedOrganizer();
        CampaignRef ref = createCampaign(owner.token(), campaignBody("Quyền duyệt " + token()));

        postJson(adminUrl(ref.publicId(), "approve"), null, owner.token()).andExpect(status().isForbidden());
        postJson(adminUrl(ref.publicId(), "approve"), null, adminToken())      // còn DRAFT
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
    }

    @Test
    void review_twoAdminsApprovingAtTheSameTime_onlyOneSucceeds() throws Exception {
        OrganizerAccount owner = newApprovedOrganizer();
        CampaignRef ref = createCampaign(owner.token(), campaignBody("Duyệt đồng thời " + token()));
        postJson(url(ref.publicId(), "submit"), null, owner.token());
        String admin = adminToken();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return postJson(adminUrl(ref.publicId(), "approve"), null, admin).andReturn().getResponse().getStatus();
            }));
        }
        start.countDown();
        List<Integer> statuses = new ArrayList<>(List.of(futures.get(0).get(), futures.get(1).get()));
        pool.shutdown();
        Collections.sort(statuses);

        assertThat(statuses).containsExactly(200, 409);
    }

    // ------------------------------------------------------------------ danh sách công khai và chi tiết (CP-09, CP-10)

    @Test
    void list_showsOnlyPubliclyVisibleCampaigns_neverDraftsOrPendingOnes() throws Exception {
        OrganizerAccount owner = newApprovedOrganizer();
        String tag = token();
        CampaignRef draft = createCampaign(owner.token(), campaignBody("Nháp " + tag));
        CampaignRef pending = createCampaign(owner.token(), campaignBody("Chờ duyệt " + tag));
        CampaignRef approved = createCampaign(owner.token(), campaignBody("Đã duyệt " + tag));
        postJson(url(pending.publicId(), "submit"), null, owner.token());
        postJson(url(approved.publicId(), "submit"), null, owner.token());
        postJson(adminUrl(approved.publicId(), "approve"), null, adminToken());

        JsonNode page = body(getJson("/api/v1/campaigns?q=" + tag, null).andExpect(status().isOk()));

        assertThat(page.get("content").findValuesAsText("publicId")).containsExactly(approved.publicId());
        assertThat(page.get("totalElements").asInt()).isEqualTo(1);
        assertThat(draft.publicId()).isNotEqualTo(approved.publicId());
    }

    @Test
    void list_searchIgnoresVietnameseDiacritics_andFiltersByCategoryProvinceAndType() throws Exception {
        OrganizerAccount owner = newApprovedOrganizer();
        String tag = token();
        var body = campaignBody("Xây dựng trường học Điện Biên " + tag);
        body.put("province", "Điện Biên");
        CampaignRef ref = createCampaign(owner.token(), body);
        postJson(url(ref.publicId(), "submit"), null, owner.token());
        postJson(adminUrl(ref.publicId(), "approve"), null, adminToken());

        getJson("/api/v1/campaigns?q=xay dung truong hoc " + tag, null)
                .andExpect(jsonPath("$.content[0].publicId").value(ref.publicId()));
        getJson("/api/v1/campaigns?q=" + tag + "&province=dien bien", null).andExpect(jsonPath("$.totalElements").value(1));
        getJson("/api/v1/campaigns?q=" + tag + "&province=Hà Giang", null).andExpect(jsonPath("$.totalElements").value(0));
        getJson("/api/v1/campaigns?q=" + tag + "&categoryId=" + categoryId(), null).andExpect(jsonPath("$.totalElements").value(1));
        getJson("/api/v1/campaigns?q=" + tag + "&type=VOLUNTEER", null).andExpect(jsonPath("$.totalElements").value(0));
        getJson("/api/v1/campaigns?q=" + tag + "&status=DRAFT", null).andExpect(status().isBadRequest());
    }

    @Test
    void list_sortsByRaisedAmount_andPaginates() throws Exception {
        OrganizerAccount owner = newApprovedOrganizer();
        String tag = token();
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            CampaignRef ref = createCampaign(owner.token(), campaignBody("Xếp hạng " + tag + " số " + i));
            postJson(url(ref.publicId(), "submit"), null, owner.token());
            postJson(adminUrl(ref.publicId(), "approve"), null, adminToken());
            jdbc.update("UPDATE campaigns SET raised_amount = ?, donation_count = ? WHERE public_id = ?::uuid",
                    (i + 1) * 1_000_000L, 10 - i, ref.publicId());
            ids.add(ref.publicId());
        }

        getJson("/api/v1/campaigns?q=" + tag + "&sort=MOST_RAISED", null)
                .andExpect(jsonPath("$.content[0].publicId").value(ids.get(2)))
                .andExpect(jsonPath("$.content[2].publicId").value(ids.get(0)));
        getJson("/api/v1/campaigns?q=" + tag + "&sort=MOST_SUPPORTERS", null)
                .andExpect(jsonPath("$.content[0].publicId").value(ids.get(0)));
        getJson("/api/v1/campaigns?q=" + tag + "&size=2&page=1", null)
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
        getJson("/api/v1/campaigns?q=" + tag + "&size=100000", null).andExpect(jsonPath("$.size").value(50));
    }

    @Test
    void list_searchTextIsNeverInterpretedAsSql() throws Exception {
        getJson("/api/v1/campaigns?q=' OR 1=1; DROP TABLE campaigns; --", null).andExpect(status().isOk());
        getJson("/api/v1/campaigns?q=" + "a".repeat(2000), null).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM campaigns", Integer.class)).isNotNull();
    }

    @Test
    void detail_draftIsHiddenFromEveryoneButTheOwnerAndAdmin() throws Exception {
        OrganizerAccount owner = newApprovedOrganizer();
        Account stranger = newAccount();
        CampaignRef draft = createCampaign(owner.token(), campaignBody("Nháp riêng " + token()));
        String path = "/api/v1/campaigns/" + draft.slug();

        getJson(path, null).andExpect(status().isNotFound());
        getJson(path, stranger.token()).andExpect(status().isNotFound());
        getJson(path, owner.token()).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DRAFT"));
        getJson(path, adminToken()).andExpect(status().isOk());
    }

    @Test
    void detail_publicCampaignShowsProgress_countsViews_andHidesTheReviewHistory() throws Exception {
        ActiveCampaign active = newActiveCampaign();
        jdbc.update("UPDATE campaigns SET raised_amount = 7500000, donation_count = 12 WHERE public_id = ?::uuid", active.publicId());
        String path = "/api/v1/campaigns/" + active.slug();

        getJson(path, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.progressPercent").value(150))           // vượt mục tiêu 5 triệu (BR-CP-7)
                .andExpect(jsonPath("$.donationCount").value(12))
                .andExpect(jsonPath("$.daysLeft").isNumber())
                .andExpect(jsonPath("$.description").isNotEmpty())
                .andExpect(jsonPath("$.lastReview").doesNotExist());
        getJson(path, null);
        Long views = jdbc.queryForObject("SELECT view_count FROM campaigns WHERE public_id = ?::uuid", Long.class, active.publicId());
        assertThat(views).isEqualTo(2);
        getJson(path, active.ownerToken());                                    // chủ xem không tính lượt
        assertThat(jdbc.queryForObject("SELECT view_count FROM campaigns WHERE public_id = ?::uuid", Long.class, active.publicId()))
                .isEqualTo(2);
        getJson("/api/v1/campaigns/khong-ton-tai", null).andExpect(status().isNotFound());
    }

    @Test
    void myCampaigns_listsEveryStatusOfTheOwnersCampaignsOnly() throws Exception {
        OrganizerAccount owner = newApprovedOrganizer();
        OrganizerAccount other = newApprovedOrganizer();
        CampaignRef mine = createCampaign(owner.token(), campaignBody("Của tôi"));
        createCampaign(other.token(), campaignBody("Của người khác"));

        JsonNode page = body(getJson("/api/v1/organizers/me/campaigns", owner.token()).andExpect(status().isOk()));
        assertThat(page.get("content").findValuesAsText("publicId")).containsExactly(mine.publicId());
        getJson("/api/v1/organizers/me/campaigns", newAccount().token()).andExpect(status().isForbidden());
        getJson("/api/v1/organizers/me/campaigns", null).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ nổi bật, cập nhật, theo dõi

    @Test
    void featured_adminPinsActiveCampaign_andItAppearsInTheFeaturedList() throws Exception {
        ActiveCampaign active = newActiveCampaign();

        patchJson("/api/v1/admin/campaigns/" + active.publicId() + "/featured", Map.of("featured", true), active.ownerToken())
                .andExpect(status().isForbidden());
        patchJson("/api/v1/admin/campaigns/" + active.publicId() + "/featured", Map.of("featured", true), adminToken())
                .andExpect(status().isOk()).andExpect(jsonPath("$.featured").value(true));

        getJson("/api/v1/campaigns/featured?limit=20", null)
                .andExpect(jsonPath("$[*].publicId", hasItem(active.publicId())));

        patchJson("/api/v1/admin/campaigns/" + active.publicId() + "/featured", Map.of("featured", false), adminToken());
        getJson("/api/v1/campaigns/featured?limit=20", null)
                .andExpect(jsonPath("$[*].publicId", not(hasItem(active.publicId()))));
    }

    @Test
    void progressUpdates_ownerPostsOnActiveCampaign_publicReadsSanitizedTimeline() throws Exception {
        ActiveCampaign active = newActiveCampaign();

        postJson(url(active.publicId(), "updates"),
                Map.of("title", "Đã xây xong móng", "content", "<p>Xong móng</p><script>alert(1)</script>"), active.ownerToken())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.content", not(containsString("script"))));
        getJson(url(active.publicId(), "updates"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].title").value("Đã xây xong móng"));
        assertThat(events.stream(CampaignEvents.CampaignUpdatePostedEvent.class)).anyMatch(e -> e.updateTitle().equals("Đã xây xong móng"));

        postJson(url(active.publicId(), "updates"), Map.of("title", "x", "content", "y"), newAccount().token())
                .andExpect(status().isForbidden());
    }

    @Test
    void progressUpdates_notAllowedBeforeTheCampaignStarts() throws Exception {
        OrganizerAccount owner = newApprovedOrganizer();
        CampaignRef draft = createCampaign(owner.token(), campaignBody("Chưa chạy " + token()));

        postJson(url(draft.publicId(), "updates"), Map.of("title", "x", "content", "y"), owner.token())
                .andExpect(status().isConflict());
    }

    @Test
    void follow_isIdempotent_requiresLogin_andCannotTargetHiddenCampaigns() throws Exception {
        ActiveCampaign active = newActiveCampaign();
        Account fan = newAccount();

        postJson(url(active.publicId(), "follow"), null, fan.token()).andExpect(status().isNoContent());
        postJson(url(active.publicId(), "follow"), null, fan.token()).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM campaign_follows f JOIN users u ON u.id = f.user_id WHERE u.email = ?",
                Integer.class, fan.email())).isEqualTo(1);
        deleteJson(url(active.publicId(), "follow"), fan.token()).andExpect(status().isNoContent());
        deleteJson(url(active.publicId(), "follow"), fan.token()).andExpect(status().isNoContent());

        postJson(url(active.publicId(), "follow"), null, null).andExpect(status().isUnauthorized());
        CampaignRef draft = createCampaign(newApprovedOrganizer().token(), campaignBody("Nháp ẩn " + token()));
        postJson(url(draft.publicId(), "follow"), null, fan.token()).andExpect(status().isNotFound());
    }

    @Test
    void detail_forLoggedInUser_includesFollowingFlag_butNotForGuests() throws Exception {
        ActiveCampaign active = newActiveCampaign();
        Account fan = newAccount();
        String path = "/api/v1/campaigns/" + active.slug();

        getJson(path, null).andExpect(jsonPath("$.following").doesNotExist());
        getJson(path, fan.token()).andExpect(jsonPath("$.following").value(false));
        postJson(url(active.publicId(), "follow"), null, fan.token()).andExpect(status().isNoContent());
        getJson(path, fan.token()).andExpect(jsonPath("$.following").value(true));
        deleteJson(url(active.publicId(), "follow"), fan.token()).andExpect(status().isNoContent());
        getJson(path, fan.token()).andExpect(jsonPath("$.following").value(false));
        getJson(path, null).andExpect(jsonPath("$.following").doesNotExist());
    }

    @Test
    void delete_draftWithoutMoneyIsRemoved_publicCampaignCannotBeDeleted() throws Exception {
        OrganizerAccount owner = newApprovedOrganizer();
        CampaignRef draft = createCampaign(owner.token(), campaignBody("Xóa được " + token()));

        deleteJson("/api/v1/campaigns/" + draft.publicId(), owner.token()).andExpect(status().isNoContent());
        getJson("/api/v1/campaigns/" + draft.slug(), owner.token()).andExpect(status().isNotFound());

        ActiveCampaign active = newActiveCampaign();
        deleteJson("/api/v1/campaigns/" + active.publicId(), active.ownerToken())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CAMPAIGN_NOT_EDITABLE"));
    }

    // ------------------------------------------------------------------ vòng đời tự động (CP-05, CP-07)

    @Test
    void lifecycle_approvedCampaignActivatesOnItsStartDate_andEndsAfterItsEndDate() throws Exception {
        OrganizerAccount owner = newApprovedOrganizer();
        var body = campaignBody("Vòng đời " + token());
        body.put("startDate", "2032-01-10");
        body.put("endDate", "2032-01-20");
        CampaignRef ref = createCampaign(owner.token(), body);
        postJson(url(ref.publicId(), "submit"), null, owner.token());
        postJson(adminUrl(ref.publicId(), "approve"), null, adminToken());

        lifecycle.activateDue(LocalDate.of(2032, 1, 9));
        assertThat(statusOf(ref)).isEqualTo("APPROVED");              // chưa tới ngày bắt đầu
        lifecycle.activateDue(LocalDate.of(2032, 1, 10));
        assertThat(statusOf(ref)).isEqualTo("ACTIVE");

        lifecycle.endExpired(LocalDate.of(2032, 1, 20));
        assertThat(statusOf(ref)).isEqualTo("ACTIVE");                // ngày kết thúc tính trọn ngày
        lifecycle.endExpired(LocalDate.of(2032, 1, 21));
        assertThat(statusOf(ref)).isEqualTo("ENDED");
        assertThat(jdbc.queryForObject("SELECT report_deadline::text FROM campaigns WHERE public_id = ?::uuid", String.class,
                ref.publicId())).isEqualTo("2032-02-20");
        assertThat(events.stream(CampaignEvents.CampaignEndedEvent.class))
                .anyMatch(e -> e.campaignPublicId().toString().equals(ref.publicId()));
    }

    @Test
    void lifecycle_pausedCampaignAlsoEndsWhenExpired_andDraftsAreNeverTouched() throws Exception {
        OrganizerAccount owner = newApprovedOrganizer();
        var body = campaignBody("Hết hạn khi tạm dừng " + token());
        body.put("startDate", "2031-01-10");
        body.put("endDate", "2031-01-20");
        CampaignRef paused = createCampaign(owner.token(), body);
        CampaignRef draft = createCampaign(owner.token(), body);
        postJson(url(paused.publicId(), "submit"), null, owner.token());
        postJson(adminUrl(paused.publicId(), "approve"), null, adminToken());
        setCampaignStatus(paused.publicId(), "PAUSED");

        lifecycle.endExpired(LocalDate.of(2031, 1, 21));

        assertThat(statusOf(paused)).isEqualTo("ENDED");
        assertThat(statusOf(draft)).isEqualTo("DRAFT");
    }

    private String statusOf(CampaignRef ref) {
        return jdbc.queryForObject("SELECT status FROM campaigns WHERE public_id = ?::uuid", String.class, ref.publicId());
    }

    // ------------------------------------------------------------------ danh mục (CP-13)

    @Test
    void categories_publicListIsSeeded_adminManagesThem_duplicatesAreRejected() throws Exception {
        getJson("/api/v1/categories", null).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(8)));

        String name = "Danh mục " + token();
        postJson("/api/v1/admin/categories", Map.of("name", name, "sortOrder", 99), newAccount().token()).andExpect(status().isForbidden());
        JsonNode created = body(postJson("/api/v1/admin/categories", Map.of("name", name, "sortOrder", 99), adminToken())
                .andExpect(status().isCreated()));
        postJson("/api/v1/admin/categories", Map.of("name", name.toUpperCase(), "sortOrder", 1), adminToken())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
        postJson("/api/v1/admin/categories", Map.of("name", "Giáo dục", "sortOrder", 1), adminToken()).andExpect(status().isConflict());

        deleteJson("/api/v1/admin/categories/" + created.get("id").asLong(), adminToken()).andExpect(status().isNoContent());
        getJson("/api/v1/categories", null).andExpect(jsonPath("$[*].name", not(hasItem(name))));
    }
}
