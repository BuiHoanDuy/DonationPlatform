package com.yourname.donation.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourname.donation.TestcontainersConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Nền chung cho integration test qua HTTP (MockMvc) trên PostgreSQL thật. */
@SpringBootTest
@AutoConfigureMockMvc
@org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability   // Boot mặc định tắt xuất metrics khi test
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, TestSupportConfiguration.class})
@RecordApplicationEvents
public abstract class ApiTestBase {

    protected static final String PASSWORD = "Passw0rd123";
    protected static final String ADMIN_EMAIL = "admin@test.local";
    protected static final String ADMIN_PASSWORD = "AdminPass123";

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected ObjectMapper json;
    @Autowired
    protected ApplicationEvents events;

    protected String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@test.local";
    }

    private ResultActions send(MockHttpServletRequestBuilder builder, Object body, String accessToken) throws Exception {
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        if (accessToken != null) {
            builder.header("Authorization", "Bearer " + accessToken);
        }
        return mvc.perform(builder);
    }

    protected ResultActions postJson(String url, Object body) throws Exception {
        return send(post(url), body, null);
    }

    protected ResultActions postJson(String url, Object body, String token) throws Exception {
        return send(post(url), body, token);
    }

    protected ResultActions putJson(String url, Object body, String token) throws Exception {
        return send(put(url), body, token);
    }

    protected ResultActions patchJson(String url, Object body, String token) throws Exception {
        return send(patch(url), body, token);
    }

    protected ResultActions getJson(String url, String token) throws Exception {
        return send(get(url), null, token);
    }

    protected ResultActions deleteJson(String url, String token) throws Exception {
        return send(delete(url), null, token);
    }

    protected JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    /** Upload multipart; contentType do client khai báo cố tình để mặc định, server không được tin giá trị này. */
    protected ResultActions upload(String token, String fileName, byte[] content, String refType) throws Exception {
        var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/v1/files")
                .file(new org.springframework.mock.web.MockMultipartFile("file", fileName, "text/html", content));
        if (refType != null) {
            request.param("refType", refType);
        }
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mvc.perform(request);
    }

    /** Upload hợp lệ và trả về publicId của file. */
    protected String uploadOk(String token, byte[] content, String refType) throws Exception {
        return body(upload(token, "file.bin", content, refType).andExpect(status().isCreated())).get("publicId").asText();
    }

    /** Người dùng đã đăng nhập; token và email để test tiếp. */
    public record Account(String email, String token, String refreshToken, String publicId) {
    }

    protected Account newAccount() throws Exception {
        String email = uniqueEmail();
        JsonNode tokens = registerAndLogin(email);
        String token = accessOf(tokens);
        return new Account(email, token, tokens.get("refreshToken").asText(),
                body(getJson("/api/v1/users/me", token)).get("publicId").asText());
    }

    /** Hồ sơ người tổ chức mới đã được Admin duyệt; trả về tài khoản và publicId hồ sơ. */
    public record OrganizerAccount(Account account, String organizerId) {
        public String token() {
            return account.token();
        }
    }

    protected Map<String, Object> organizerRequest(String name, String documentFileId) {
        return Map.of("organizationName", name, "organizationType", "GROUP", "description", "Nhóm thiện nguyện",
                "representativeName", "Nguyễn Văn A", "contactPhone", "0901234567",
                "documents", java.util.List.of(Map.of("docType", "ID_CARD", "fileId", documentFileId)));
    }

    protected OrganizerAccount newPendingOrganizer() throws Exception {
        Account account = newAccount();
        String docId = uploadOk(account.token(), com.yourname.donation.support.TestFiles.pdf(), "ORGANIZER_DOC");
        String organizerId = body(postJson("/api/v1/organizers/apply",
                organizerRequest("Nhóm " + uniqueEmail().substring(5, 15), docId), account.token())
                .andExpect(status().isCreated())).get("publicId").asText();
        return new OrganizerAccount(account, organizerId);
    }

    /** Người tổ chức đã được duyệt và đã xác thực email (đủ điều kiện tạo chiến dịch). */
    protected OrganizerAccount newApprovedOrganizer() throws Exception {
        OrganizerAccount organizer = newPendingOrganizer();
        postJson("/api/v1/admin/organizers/" + organizer.organizerId() + "/approve", null, adminToken())
                .andExpect(status().isOk());
        verifyEmailInDb(organizer.account().email());
        return organizer;
    }

    protected void verifyEmailInDb(String email) {
        jdbc.update("UPDATE users SET email_verified_at = now(), status = 'ACTIVE' WHERE email = ? AND status = 'PENDING_VERIFICATION'", email);
    }

    protected long categoryId() {
        return jdbc.queryForObject("SELECT id FROM categories WHERE slug = 'giao-duc'", Long.class);
    }

    /** Thân request tạo chiến dịch hợp lệ (gây quỹ 5 triệu, 2035-03-01 -> 2035-04-01); test sửa lại các trường cần thiết. */
    protected Map<String, Object> campaignBody(String title) {
        var body = new java.util.HashMap<String, Object>();
        body.put("title", title);
        body.put("shortDescription", "Mô tả ngắn của chiến dịch");
        body.put("description", "<p>Nội dung chi tiết của chiến dịch</p>");
        body.put("categoryId", categoryId());
        body.put("type", "FUNDRAISING");
        body.put("province", "Hà Giang");
        body.put("goalAmount", 5_000_000);
        body.put("startDate", "2035-03-01");
        body.put("endDate", "2035-04-01");
        return body;
    }

    public record CampaignRef(String publicId, String slug) {
    }

    protected CampaignRef createCampaign(String token, Map<String, Object> body) throws Exception {
        JsonNode created = body(postJson("/api/v1/campaigns", body, token).andExpect(status().isCreated()));
        return new CampaignRef(created.get("publicId").asText(), created.get("slug").asText());
    }

    protected void setCampaignStatus(String publicId, String status) {
        jdbc.update("UPDATE campaigns SET status = ? WHERE public_id = ?::uuid", status, publicId);
    }

    /** Chiến dịch đang ACTIVE cùng người tổ chức sở hữu, tạo qua luồng thật rồi chuyển ACTIVE bằng DB (bỏ qua chờ ngày bắt đầu). */
    public record ActiveCampaign(OrganizerAccount organizer, String publicId, String slug) {
        public String ownerToken() {
            return organizer.token();
        }
    }

    protected ActiveCampaign newActiveCampaign() throws Exception {
        OrganizerAccount organizer = newApprovedOrganizer();
        CampaignRef ref = createCampaign(organizer.token(), campaignBody("Chiến dịch " + uniqueEmail().substring(5, 13)));
        postJson("/api/v1/campaigns/" + ref.publicId() + "/submit", null, organizer.token()).andExpect(status().isOk());
        postJson("/api/v1/admin/campaigns/" + ref.publicId() + "/approve", null, adminToken()).andExpect(status().isOk());
        setCampaignStatus(ref.publicId(), "ACTIVE");
        return new ActiveCampaign(organizer, ref.publicId(), ref.slug());
    }

    /** Một khoản quyên góp thành công (khách, mock gateway) để chiến dịch có tiền trong quỹ. */
    protected void fund(ActiveCampaign campaign, long amount) throws Exception {
        JsonNode created = body(postJson("/api/v1/campaigns/" + campaign.publicId() + "/donations",
                Map.of("amount", amount, "anonymous", false, "donorName", "Mạnh Thường Quân", "donorEmail", "mtq@example.com"))
                .andExpect(status().isCreated()));
        postJson("/api/v1/payments/mock/simulate", Map.of("ref", created.get("transactionRef").asText(), "success", true))
                .andExpect(status().isOk());
    }

    protected long ledgerBalance(String campaignPublicId) {
        return jdbc.queryForObject("SELECT coalesce(sum(l.amount),0) FROM ledger_entries l JOIN campaigns c ON c.id = l.campaign_id "
                + "WHERE c.public_id = ?::uuid", Long.class, campaignPublicId);
    }

    protected ResultActions register(String email, String password) throws Exception {
        return postJson("/api/v1/auth/register",
                Map.of("email", email, "password", password, "fullName", "Người Dùng Test"));
    }

    protected ResultActions login(String email, String password) throws Exception {
        return postJson("/api/v1/auth/login", Map.of("email", email, "password", password));
    }

    /** Đăng ký + đăng nhập một người dùng mới, trả về JSON chứa accessToken/refreshToken. */
    protected JsonNode registerAndLogin(String email) throws Exception {
        register(email, PASSWORD).andExpect(status().isCreated());
        return body(login(email, PASSWORD).andExpect(status().isOk()));
    }

    protected String accessOf(JsonNode tokens) {
        return tokens.get("accessToken").asText();
    }

    protected String adminToken() throws Exception {
        return accessOf(body(login(ADMIN_EMAIL, ADMIN_PASSWORD).andExpect(status().isOk())));
    }
}
