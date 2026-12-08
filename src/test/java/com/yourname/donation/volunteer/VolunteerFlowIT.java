package com.yourname.donation.volunteer;

import com.fasterxml.jackson.databind.JsonNode;
import com.yourname.donation.support.ApiTestBase;
import com.yourname.donation.volunteer.application.VolunteerReminderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VolunteerFlowIT extends ApiTestBase {

    @Autowired
    VolunteerReminderService reminders;

    /** Chiến dịch ACTIVE loại HYBRID (nhận cả quyên góp lẫn tình nguyện viên). */
    private ActiveCampaign volunteerCampaign() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        jdbc.update("UPDATE campaigns SET type = 'HYBRID' WHERE public_id = ?::uuid", campaign.publicId());
        return campaign;
    }

    private Map<String, Object> positionBody(String title, int quantity, Instant start, Duration length) {
        var body = new HashMap<String, Object>();
        body.put("title", title);
        body.put("description", "Phát cơm cho bà con");
        body.put("quantity", quantity);
        body.put("startTime", start.toString());
        body.put("endTime", start.plus(length).toString());
        body.put("location", "Trường tiểu học Đồng Văn");
        return body;
    }

    private long createPosition(ActiveCampaign c, int quantity, Instant start, Duration length) throws Exception {
        return body(postJson("/api/v1/campaigns/" + c.publicId() + "/positions",
                positionBody("Phát cơm", quantity, start, length), c.ownerToken()).andExpect(status().isCreated())).get("id").asLong();
    }

    private long createPosition(ActiveCampaign c, int quantity) throws Exception {
        return createPosition(c, quantity, Instant.now().plus(Duration.ofDays(10)), Duration.ofHours(4));
    }

    private long register(Account volunteer, long positionId) throws Exception {
        return body(postJson("/api/v1/positions/" + positionId + "/register",
                Map.of("contactPhone", "0901234567", "introduction", "Em muốn giúp"), volunteer.token())
                .andExpect(status().isCreated())).get("id").asLong();
    }

    private void moveStart(long positionId, Duration fromNow, Duration length) {
        jdbc.update("UPDATE volunteer_positions SET start_time = ?, end_time = ? WHERE id = ?",
                java.sql.Timestamp.from(Instant.now().plus(fromNow)), java.sql.Timestamp.from(Instant.now().plus(fromNow).plus(length)), positionId);
    }

    private int approvedCount(long positionId) {
        return jdbc.queryForObject("SELECT approved_count FROM volunteer_positions WHERE id = ?", Integer.class, positionId);
    }

    private String positionStatus(long positionId) {
        return jdbc.queryForObject("SELECT status FROM volunteer_positions WHERE id = ?", String.class, positionId);
    }

    // ------------------------------------------------------------------ VL-01 vị trí

    @Test
    void createPosition_ownerOnly_forVolunteerCampaigns_withAFutureValidSchedule() throws Exception {
        ActiveCampaign c = volunteerCampaign();
        String url = "/api/v1/campaigns/" + c.publicId() + "/positions";
        Instant future = Instant.now().plus(Duration.ofDays(5));

        postJson(url, positionBody("Dạy học", 5, future, Duration.ofHours(3)), c.ownerToken())
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.approvedCount").value(0)).andExpect(jsonPath("$.quantity").value(5));
        postJson(url, positionBody("Của người khác", 5, future, Duration.ofHours(3)), newApprovedOrganizer().token())
                .andExpect(status().isForbidden());
        postJson(url, positionBody("Quá khứ", 5, Instant.now().minusSeconds(3600), Duration.ofHours(3)), c.ownerToken())
                .andExpect(status().isBadRequest());
        postJson(url, positionBody("Kết thúc trước bắt đầu", 5, future, Duration.ofHours(-1)), c.ownerToken())
                .andExpect(status().isBadRequest());
        postJson(url, positionBody("Không ai", 0, future, Duration.ofHours(3)), c.ownerToken())
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("quantity"));

        ActiveCampaign donationOnly = newActiveCampaign();                           // FUNDRAISING: không tuyển TNV
        postJson("/api/v1/campaigns/" + donationOnly.publicId() + "/positions", positionBody("X", 5, future, Duration.ofHours(3)),
                donationOnly.ownerToken()).andExpect(status().isBadRequest());
        getJson(url, null).andExpect(status().isOk()).andExpect(jsonPath("$[0].title").value("Dạy học"));
    }

    // ------------------------------------------------------------------ VL-02 đăng ký

    @Test
    void register_onceOnly_andOnlyForActiveCampaignsAndFuturePositions() throws Exception {
        ActiveCampaign c = volunteerCampaign();
        long position = createPosition(c, 5);
        Account volunteer = newAccount();

        long registrationId = register(volunteer, position);
        assertThat(registrationId).isPositive();
        postJson("/api/v1/positions/" + position + "/register", Map.of("contactPhone", "0901234567"), volunteer.token())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_REGISTERED"));
        postJson("/api/v1/positions/" + position + "/register", Map.of("contactPhone", "0901234567"), null)
                .andExpect(status().isUnauthorized());
        postJson("/api/v1/positions/" + position + "/register", Map.of("contactPhone", "abc"), newAccount().token())
                .andExpect(status().isBadRequest());
        postJson("/api/v1/positions/99999999/register", Map.of("contactPhone", "0901234567"), newAccount().token())
                .andExpect(status().isNotFound());

        setCampaignStatus(c.publicId(), "PAUSED");
        postJson("/api/v1/positions/" + position + "/register", Map.of("contactPhone", "0901234567"), newAccount().token())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CAMPAIGN_NOT_ACCEPTING"));
        setCampaignStatus(c.publicId(), "ACTIVE");
        moveStart(position, Duration.ofMinutes(-5), Duration.ofHours(2));
        postJson("/api/v1/positions/" + position + "/register", Map.of("contactPhone", "0901234567"), newAccount().token())
                .andExpect(status().isConflict());
    }

    @Test
    void register_cannotOverlapAnotherActiveRegistration_butBackToBackIsAllowed() throws Exception {
        ActiveCampaign a = volunteerCampaign();
        ActiveCampaign b = volunteerCampaign();
        Instant start = Instant.now().plus(Duration.ofDays(8));
        long first = createPosition(a, 5, start, Duration.ofHours(4));
        long overlapping = createPosition(b, 5, start.plus(Duration.ofHours(2)), Duration.ofHours(4));
        long backToBack = createPosition(b, 5, start.plus(Duration.ofHours(4)), Duration.ofHours(2));       // bắt đầu đúng lúc kia kết thúc
        Account volunteer = newAccount();

        long firstRegistration = register(volunteer, first);
        postJson("/api/v1/positions/" + overlapping + "/register", Map.of("contactPhone", "0901234567"), volunteer.token())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SCHEDULE_CONFLICT"));
        long adjacentRegistration = register(volunteer, backToBack);                            // chạm đầu mút: không tính là trùng

        deleteJson("/api/v1/registrations/" + adjacentRegistration, volunteer.token()).andExpect(status().isOk());
        deleteJson("/api/v1/registrations/" + firstRegistration, volunteer.token()).andExpect(status().isOk());
        register(volunteer, overlapping);                                                       // hết trùng sau khi hủy hai đơn kia
    }

    // ------------------------------------------------------------------ VL-03/04 duyệt, không vượt chỗ

    @Test
    void approve_reservesSeatsAtomically_fillsThePosition_andRefusesTheExtraPerson() throws Exception {
        ActiveCampaign c = volunteerCampaign();
        long position = createPosition(c, 2);
        long r1 = register(newAccount(), position);
        long r2 = register(newAccount(), position);
        long r3 = register(newAccount(), position);

        postJson("/api/v1/registrations/" + r1 + "/approve", null, c.ownerToken())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        assertThat(approvedCount(position)).isEqualTo(1);
        assertThat(positionStatus(position)).isEqualTo("OPEN");
        postJson("/api/v1/registrations/" + r2 + "/approve", null, c.ownerToken()).andExpect(status().isOk());
        assertThat(positionStatus(position)).isEqualTo("FULL");

        postJson("/api/v1/registrations/" + r3 + "/approve", null, c.ownerToken())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("POSITION_FULL"));
        assertThat(jdbc.queryForObject("SELECT status FROM volunteer_registrations WHERE id = ?", String.class, r3)).isEqualTo("PENDING");
        assertThat(approvedCount(position)).isEqualTo(2);
        postJson("/api/v1/registrations/" + r1 + "/approve", null, c.ownerToken()).andExpect(status().isConflict());   // đã duyệt rồi
        postJson("/api/v1/positions/" + position + "/register", Map.of("contactPhone", "0901234567"), newAccount().token())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("POSITION_FULL"));
    }

    @Test
    void approve_onlyTheCampaignManager_andRejectNeedsAReason() throws Exception {
        ActiveCampaign c = volunteerCampaign();
        long position = createPosition(c, 5);
        long registration = register(newAccount(), position);

        postJson("/api/v1/registrations/" + registration + "/approve", null, newApprovedOrganizer().token()).andExpect(status().isForbidden());
        postJson("/api/v1/registrations/" + registration + "/approve", null, newAccount().token()).andExpect(status().isForbidden());
        postJson("/api/v1/registrations/" + registration + "/reject", Map.of("reason", " "), c.ownerToken()).andExpect(status().isBadRequest());
        postJson("/api/v1/registrations/" + registration + "/reject", Map.of("reason", "Đã đủ người có kinh nghiệm"), c.ownerToken())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectReason").value("Đã đủ người có kinh nghiệm"));
        getJson("/api/v1/positions/" + position + "/registrations", newAccount().token()).andExpect(status().isForbidden());
    }

    @Test
    void concurrency_50PeopleApprovedAtOnceForTenSeats_exactlyTenGetIn() throws Exception {
        ActiveCampaign c = volunteerCampaign();
        long position = createPosition(c, 10);
        List<Long> registrations = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            registrations.add(register(newAccount(), position));
        }

        ExecutorService pool = Executors.newFixedThreadPool(20);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (long id : registrations) {
            results.add(pool.submit(() -> {
                start.await();
                return postJson("/api/v1/registrations/" + id + "/approve", null, c.ownerToken()).andReturn().getResponse().getStatus();
            }));
        }
        start.countDown();
        int ok = 0;
        int full = 0;
        for (Future<Integer> result : results) {
            int code = result.get();
            if (code == 200) {
                ok++;
            } else if (code == 409) {
                full++;
            }
        }
        pool.shutdown();

        assertThat(ok).isEqualTo(10);
        assertThat(full).isEqualTo(40);
        assertThat(approvedCount(position)).isEqualTo(10);
        assertThat(positionStatus(position)).isEqualTo("FULL");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM volunteer_registrations WHERE position_id = ? AND status = 'APPROVED'",
                Integer.class, position)).isEqualTo(10);
    }

    // ------------------------------------------------------------------ VL-05 hủy

    @Test
    void cancel_returnsTheSeat_reopensAFullPosition_andAllowsRegisteringAgain() throws Exception {
        ActiveCampaign c = volunteerCampaign();
        long position = createPosition(c, 1);
        Account volunteer = newAccount();
        long registration = register(volunteer, position);
        postJson("/api/v1/registrations/" + registration + "/approve", null, c.ownerToken());
        assertThat(positionStatus(position)).isEqualTo("FULL");

        deleteJson("/api/v1/registrations/" + registration, newAccount().token()).andExpect(status().isNotFound());     // không hủy hộ người khác
        deleteJson("/api/v1/registrations/" + registration, volunteer.token())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED")).andExpect(jsonPath("$.lateCancelled").value(false));

        assertThat(approvedCount(position)).isZero();
        assertThat(positionStatus(position)).isEqualTo("OPEN");
        register(volunteer, position);
        deleteJson("/api/v1/registrations/" + registration, volunteer.token()).andExpect(status().isConflict());        // đã hủy rồi
    }

    @Test
    void cancel_withinTheLast24Hours_isRecordedAsLate_andNotAllowedAfterStart() throws Exception {
        ActiveCampaign c = volunteerCampaign();
        long position = createPosition(c, 5);
        Account volunteer = newAccount();
        long registration = register(volunteer, position);
        moveStart(position, Duration.ofHours(10), Duration.ofHours(2));

        deleteJson("/api/v1/registrations/" + registration, volunteer.token()).andExpect(jsonPath("$.lateCancelled").value(true));

        long second = register(volunteer, position);
        moveStart(position, Duration.ofMinutes(-30), Duration.ofHours(2));
        deleteJson("/api/v1/registrations/" + second, volunteer.token()).andExpect(status().isConflict());
    }

    // ------------------------------------------------------------------ VL-07/08 điểm danh, giờ

    @Test
    void checkIn_onlyApprovedOnesAfterTheStart_recordsHoursForTheVolunteerProfile() throws Exception {
        ActiveCampaign c = volunteerCampaign();
        long position = createPosition(c, 5);
        Account present = newAccount();
        Account absent = newAccount();
        Account pending = newAccount();
        long presentReg = register(present, position);
        long absentReg = register(absent, position);
        long pendingReg = register(pending, position);
        postJson("/api/v1/registrations/" + presentReg + "/approve", null, c.ownerToken());
        postJson("/api/v1/registrations/" + absentReg + "/approve", null, c.ownerToken());

        postJson("/api/v1/registrations/" + presentReg + "/check-in", Map.of("attended", true), c.ownerToken())
                .andExpect(status().isConflict());                                              // chưa tới giờ
        moveStart(position, Duration.ofMinutes(-30), Duration.ofHours(3));

        postJson("/api/v1/registrations/" + pendingReg + "/check-in", Map.of("attended", true), c.ownerToken())
                .andExpect(status().isConflict());                                              // BR-VL-5: chưa được duyệt
        postJson("/api/v1/registrations/" + presentReg + "/check-in", Map.of("attended", true, "hours", 25), c.ownerToken())
                .andExpect(status().isBadRequest());
        postJson("/api/v1/registrations/" + presentReg + "/check-in", Map.of("attended", true), newAccount().token())
                .andExpect(status().isForbidden());
        postJson("/api/v1/registrations/" + presentReg + "/check-in", Map.of("attended", true), c.ownerToken())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ATTENDED"))
                .andExpect(jsonPath("$.volunteerHours").value(3.0));                            // mặc định = thời lượng hoạt động
        postJson("/api/v1/registrations/" + absentReg + "/check-in", Map.of("attended", false), c.ownerToken())
                .andExpect(jsonPath("$.status").value("ABSENT"));

        getJson("/api/v1/volunteers/me/summary", present.token())
                .andExpect(jsonPath("$.totalHours").value(3.0)).andExpect(jsonPath("$.attendedActivities").value(1));
        getJson("/api/v1/volunteers/me/summary", absent.token()).andExpect(jsonPath("$.totalHours").value(0));
        getJson("/api/v1/volunteers/me/registrations", present.token())
                .andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.content[0].status").value("ATTENDED"));
    }

    // ------------------------------------------------------------------ VL-11 xuất danh sách, VL-10 nhắc lịch

    @Test
    void export_isCsvWithBom_onlyForManagers_andNeutralizesSpreadsheetFormulas() throws Exception {
        ActiveCampaign c = volunteerCampaign();
        long position = createPosition(c, 5);
        String email = uniqueEmail();
        postJson("/api/v1/auth/register", Map.of("email", email, "password", PASSWORD, "fullName", "=HYPERLINK(\"http://evil\")"));
        Account hacker = new Account(email, accessOf(body(login(email, PASSWORD))), null, null);
        register(hacker, position);
        String url = "/api/v1/positions/" + position + "/registrations/export.csv";

        getJson(url, c.ownerToken())
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(content().string(org.hamcrest.Matchers.startsWith("﻿STT,Họ tên")))
                .andExpect(content().string(containsString("\"'=HYPERLINK(\"\"http://evil\"\")\"")))   // công thức bị vô hiệu hóa
                .andExpect(content().string(containsString("0901234567")));
        getJson(url, hacker.token()).andExpect(status().isForbidden());
        getJson(url, null).andExpect(status().isUnauthorized());
    }

    @Test
    void reminder_isSentOnceForApprovedVolunteersWhoseActivityStartsWithin24Hours() throws Exception {
        ActiveCampaign c = volunteerCampaign();
        long soon = createPosition(c, 5);
        long later = createPosition(c, 5, Instant.now().plus(Duration.ofDays(20)), Duration.ofHours(4));   // khác giờ để không trùng lịch
        Account volunteer = newAccount();
        long soonReg = register(volunteer, soon);
        long laterReg = register(volunteer, later);
        for (long id : List.of(soonReg, laterReg)) {
            postJson("/api/v1/registrations/" + id + "/approve", null, c.ownerToken());
        }
        moveStart(soon, Duration.ofHours(20), Duration.ofHours(2));
        moveStart(later, Duration.ofHours(30), Duration.ofHours(2));

        assertThat(reminders.remindUpcoming(Instant.now())).isGreaterThanOrEqualTo(1);
        assertThat(reminders.remindUpcoming(Instant.now())).isZero();                          // không nhắc lần hai

        assertThat(jdbc.queryForObject("SELECT reminded_at IS NOT NULL FROM volunteer_registrations WHERE id = ?", Boolean.class, soonReg)).isTrue();
        assertThat(jdbc.queryForObject("SELECT reminded_at IS NULL FROM volunteer_registrations WHERE id = ?", Boolean.class, laterReg)).isTrue();
        getJson("/api/v1/notifications", volunteer.token())
                .andExpect(jsonPath("$.content[?(@.type=='VOLUNTEER_REMINDER')]").isNotEmpty())
                .andExpect(jsonPath("$.content[?(@.type=='VOLUNTEER_APPROVED')]").isNotEmpty());
        JsonNode none = body(getJson("/api/v1/volunteers/me/registrations", newAccount().token()));
        assertThat(none.get("totalElements").asInt()).isZero();
    }
}
