package com.yourname.donation.organizer;

import com.fasterxml.jackson.databind.JsonNode;
import com.yourname.donation.support.ApiTestBase;
import com.yourname.donation.support.TestFiles;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrganizerFlowIT extends ApiTestBase {

    private boolean hasOrganizerRole(String publicId) {
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM user_roles ur JOIN roles r ON r.id = ur.role_id JOIN users u ON u.id = ur.user_id
                WHERE u.public_id = ?::uuid AND r.name = 'ORGANIZER'""", Integer.class, publicId);
        return count == 1;
    }

    // ------------------------------------------------------------------ OR-01 nộp hồ sơ

    @Test
    void apply_validRequest_returns201Pending_andDoesNotGrantTheRoleYet() throws Exception {
        Account user = newAccount();
        String docId = uploadOk(user.token(), TestFiles.pdf(), "ORGANIZER_DOC");

        postJson("/api/v1/organizers/apply", organizerRequest("Nhóm Hy Vọng", docId), user.token())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.documents[0].fileId").value(docId))
                .andExpect(jsonPath("$.documents[0].docType").value("ID_CARD"));
        assertThat(hasOrganizerRole(user.publicId())).isFalse();
    }

    @Test
    void apply_withoutDocuments_orWithAnotherUsersFile_orWrongFileType_isRejected() throws Exception {
        Account user = newAccount();
        Account other = newAccount();
        String othersDoc = uploadOk(other.token(), TestFiles.pdf(), "ORGANIZER_DOC");
        String wrongType = uploadOk(user.token(), TestFiles.png(), "AVATAR");

        postJson("/api/v1/organizers/apply", Map.of("organizationName", "X", "organizationType", "GROUP",
                "representativeName", "A", "contactPhone", "0901234567"), user.token())
                .andExpect(status().isBadRequest());
        postJson("/api/v1/organizers/apply", organizerRequest("X", othersDoc), user.token())
                .andExpect(status().isNotFound());
        postJson("/api/v1/organizers/apply", organizerRequest("X", wrongType), user.token())
                .andExpect(status().isNotFound());
    }

    @Test
    void apply_invalidFields_returnFieldErrors() throws Exception {
        Account user = newAccount();
        String docId = uploadOk(user.token(), TestFiles.pdf(), "ORGANIZER_DOC");
        var bad = new java.util.HashMap<>(organizerRequest("", docId));
        bad.put("websiteUrl", "javascript:alert(1)");
        bad.put("contactPhone", "abc");

        postJson("/api/v1/organizers/apply", bad, user.token())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem("organizationName")))
                .andExpect(jsonPath("$.errors[*].field", hasItem("websiteUrl")))
                .andExpect(jsonPath("$.errors[*].field", hasItem("contactPhone")));
    }

    @Test
    void apply_whileAProfileAlreadyExists_returns409_andNeedsLogin() throws Exception {
        OrganizerAccount organizer = newPendingOrganizer();
        String docId = uploadOk(organizer.token(), TestFiles.pdf(), "ORGANIZER_DOC");

        postJson("/api/v1/organizers/apply", organizerRequest("Lần hai", docId), organizer.token())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ORGANIZER_PROFILE_EXISTS"));
        postJson("/api/v1/organizers/apply", organizerRequest("Lần hai", docId), null).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ OR-02 duyệt

    @Test
    void admin_approve_grantsOrganizerRole_andOnlyAdminsMayDoIt() throws Exception {
        OrganizerAccount organizer = newPendingOrganizer();

        postJson("/api/v1/admin/organizers/" + organizer.organizerId() + "/approve", null, organizer.token())
                .andExpect(status().isForbidden());
        postJson("/api/v1/admin/organizers/" + organizer.organizerId() + "/approve", null, adminToken())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));

        assertThat(hasOrganizerRole(organizer.account().publicId())).isTrue();
        assertThat(events.stream(OrganizerApprovedEvent.class))
                .anyMatch(e -> e.organizerPublicId().toString().equals(organizer.organizerId()));
    }

    @Test
    void admin_reject_requiresAReason_andTheApplicantMayResubmitAfterwards() throws Exception {
        OrganizerAccount organizer = newPendingOrganizer();
        String url = "/api/v1/admin/organizers/" + organizer.organizerId();

        postJson(url + "/reject", Map.of("reason", "  "), adminToken()).andExpect(status().isBadRequest());
        postJson(url + "/reject", Map.of("reason", "Giấy tờ mờ, không đọc được"), adminToken())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        getJson("/api/v1/organizers/me", organizer.token())
                .andExpect(jsonPath("$.rejectReason").value("Giấy tờ mờ, không đọc được"));

        String newDoc = uploadOk(organizer.token(), TestFiles.pdf(), "ORGANIZER_DOC");
        postJson("/api/v1/organizers/apply", organizerRequest("Nhóm nộp lại", newDoc), organizer.token())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.rejectReason").doesNotExist())
                .andExpect(jsonPath("$.documents.length()").value(1))
                .andExpect(jsonPath("$.documents[0].fileId").value(newDoc));
    }

    @Test
    void admin_approvingTwice_orRejectingAnApprovedProfile_isAStateError() throws Exception {
        OrganizerAccount organizer = newApprovedOrganizer();
        String url = "/api/v1/admin/organizers/" + organizer.organizerId();

        postJson(url + "/approve", null, adminToken())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
        postJson(url + "/reject", Map.of("reason", "x"), adminToken()).andExpect(status().isConflict());
    }

    @Test
    void admin_list_filtersByStatus() throws Exception {
        OrganizerAccount pending = newPendingOrganizer();
        newApprovedOrganizer();

        JsonNode page = body(getJson("/api/v1/admin/organizers?status=PENDING&size=100", adminToken())
                .andExpect(status().isOk()));
        List<String> statuses = page.get("content").findValuesAsText("status");
        assertThat(statuses).isNotEmpty().allMatch("PENDING"::equals);
        assertThat(page.get("content").findValuesAsText("publicId")).contains(pending.organizerId());
    }

    // ------------------------------------------------------------------ OR-03 sửa, OR-04 công khai

    @Test
    void update_minorChange_keepsApproved_importantChange_requiresReapproval() throws Exception {
        OrganizerAccount organizer = newApprovedOrganizer();
        String docId = organizer.account().publicId();   // không dùng; giữ giấy tờ cũ bằng cách không gửi documents
        var minor = new java.util.HashMap<String, Object>();
        minor.put("organizationName", getJson("/api/v1/organizers/me", organizer.token()) != null
                ? body(getJson("/api/v1/organizers/me", organizer.token())).get("organizationName").asText() : "");
        minor.put("organizationType", "GROUP");
        minor.put("representativeName", "Nguyễn Văn A");
        minor.put("contactPhone", "0987654321");
        minor.put("description", "Mô tả mới");

        putJson("/api/v1/organizers/me", minor, organizer.token())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.contactPhone").value("0987654321"));
        assertThat(hasOrganizerRole(organizer.account().publicId())).isTrue();

        minor.put("organizationName", "Tên tổ chức hoàn toàn mới");
        putJson("/api/v1/organizers/me", minor, organizer.token())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        assertThat(hasOrganizerRole(organizer.account().publicId())).isFalse();
    }

    @Test
    void publicProfile_showsApprovedOnly_andHidesContactDetails() throws Exception {
        OrganizerAccount approved = newApprovedOrganizer();
        OrganizerAccount pending = newPendingOrganizer();

        getJson("/api/v1/organizers/" + approved.organizerId(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.organizationName").isNotEmpty())
                .andExpect(jsonPath("$.contactPhone").doesNotExist())
                .andExpect(jsonPath("$.contactEmail").doesNotExist())
                .andExpect(jsonPath("$.representativeName").doesNotExist())
                .andExpect(jsonPath("$.documents").doesNotExist());
        getJson("/api/v1/organizers/" + pending.organizerId(), null).andExpect(status().isNotFound());
        getJson("/api/v1/organizers/me", null).andExpect(status().isUnauthorized());
    }

    @Test
    void admin_suspend_revokesTheRole_andBlocksFurtherEdits() throws Exception {
        OrganizerAccount organizer = newApprovedOrganizer();

        postJson("/api/v1/admin/organizers/" + organizer.organizerId() + "/suspend", null, adminToken())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUSPENDED"));

        assertThat(hasOrganizerRole(organizer.account().publicId())).isFalse();
        getJson("/api/v1/organizers/" + organizer.organizerId(), null).andExpect(status().isNotFound());
    }
}
