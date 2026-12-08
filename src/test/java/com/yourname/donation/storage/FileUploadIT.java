package com.yourname.donation.storage;

import com.fasterxml.jackson.databind.JsonNode;
import com.yourname.donation.support.ApiTestBase;
import com.yourname.donation.support.TestFiles;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FileUploadIT extends ApiTestBase {

    @Value("${app.storage.local-dir}")
    String storageDir;

    private int fileRows() {
        return jdbc.queryForObject("SELECT count(*) FROM files", Integer.class);
    }

    @Test
    void upload_validPng_returns201_andPublicFileIsServedToAnonymousWithSafeHeaders() throws Exception {
        String token = accessOf(registerAndLogin(uniqueEmail()));

        JsonNode created = body(upload(token, "anh.png", TestFiles.png(), "CAMPAIGN_COVER")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contentType").value("image/png"))
                .andExpect(jsonPath("$.visibility").value("PUBLIC"))
                .andExpect(jsonPath("$.storagePath").doesNotExist()));

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/v1/files/" + created.get("publicId").asText()))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(TestFiles.png()));
    }

    @Test
    void upload_clientClaimedContentTypeIsIgnored_serverStoresTheDetectedOne() throws Exception {
        String token = accessOf(registerAndLogin(uniqueEmail()));
        // helper cố tình khai báo text/html cho nội dung JPEG
        String publicId = uploadOk(token, TestFiles.jpeg(), "AVATAR");

        String stored = jdbc.queryForObject("SELECT content_type FROM files WHERE public_id = ?::uuid", String.class, publicId);
        assertThat(stored).isEqualTo("image/jpeg");
    }

    @Test
    void upload_executableRenamedToPng_isRejectedAndNothingIsStored() throws Exception {
        String token = accessOf(registerAndLogin(uniqueEmail()));
        int before = fileRows();

        upload(token, "virus.png", TestFiles.exe(), "AVATAR")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FILE"));
        upload(token, "trang.jpg", TestFiles.html(), "AVATAR").andExpect(status().isBadRequest());
        upload(token, "rong.png", new byte[0], "AVATAR").andExpect(status().isBadRequest());

        assertThat(fileRows()).isEqualTo(before);
    }

    @Test
    void upload_over5MB_isRejected_exactly5MB_isAccepted() throws Exception {
        String token = accessOf(registerAndLogin(uniqueEmail()));
        int fiveMb = 5 * 1024 * 1024;

        upload(token, "vua.png", TestFiles.withHeader(TestFiles.png(), fiveMb), "AVATAR").andExpect(status().isCreated());
        upload(token, "qua.png", TestFiles.withHeader(TestFiles.png(), fiveMb + 1), "AVATAR")
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"));
    }

    @Test
    void upload_pathTraversalFileName_isStoredUnderRandomNameInsideTheStorageRoot() throws Exception {
        String token = accessOf(registerAndLogin(uniqueEmail()));
        String publicId = body(upload(token, "../../../evil.png", TestFiles.png(), "AVATAR")
                .andExpect(status().isCreated())).get("publicId").asText();

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT original_name, stored_name, storage_path FROM files WHERE public_id = ?::uuid", publicId);
        assertThat(row.get("original_name")).isEqualTo("evil.png");
        assertThat((String) row.get("stored_name")).matches("^[0-9a-f-]{36}\\.png$");
        Path root = Path.of(storageDir).toAbsolutePath().normalize();
        Path stored = root.resolve((String) row.get("storage_path")).normalize();
        assertThat(stored).startsWith(root);
        assertThat(Files.exists(stored)).isTrue();
    }

    @Test
    void upload_pdfWhereOnlyImagesAreAllowed_isRejected_butPdfIsAllowedForDocuments() throws Exception {
        String token = accessOf(registerAndLogin(uniqueEmail()));

        upload(token, "a.pdf", TestFiles.pdf(), "AVATAR").andExpect(status().isBadRequest());
        upload(token, "giay-phep.pdf", TestFiles.pdf(), "ORGANIZER_DOC").andExpect(status().isCreated());
    }

    @Test
    void upload_withoutToken_unknownRefType_andForbiddenRefType_areRejected() throws Exception {
        upload(null, "a.png", TestFiles.png(), "AVATAR").andExpect(status().isUnauthorized());
        String token = accessOf(registerAndLogin(uniqueEmail()));
        upload(token, "a.png", TestFiles.png(), "KHONG_CO").andExpect(status().isBadRequest());
        upload(token, "a.png", TestFiles.png(), null).andExpect(status().isBadRequest());
        upload(token, "cc.pdf", TestFiles.pdf(), "CERTIFICATE").andExpect(status().isForbidden());   // chỉ hệ thống/Admin cấp
    }

    @Test
    void privateFile_isVisibleOnlyToItsOwnerAndAdmin_othersGetNotFound() throws Exception {
        String ownerToken = accessOf(registerAndLogin(uniqueEmail()));
        String otherToken = accessOf(registerAndLogin(uniqueEmail()));
        String publicId = uploadOk(ownerToken, TestFiles.pdf(), "ORGANIZER_DOC");
        String url = "/api/v1/files/" + publicId;

        getJson(url, ownerToken).andExpect(status().isOk());
        getJson(url, adminToken()).andExpect(status().isOk());
        getJson(url, otherToken).andExpect(status().isNotFound());   // 404 thay vì 403 để không lộ file có tồn tại
        getJson(url, null).andExpect(status().isNotFound());
    }

    @Test
    void download_unknownOrMalformedId_returnsNotFoundOrBadRequest() throws Exception {
        getJson("/api/v1/files/00000000-0000-0000-0000-000000000000", null).andExpect(status().isNotFound());
        getJson("/api/v1/files/khong-phai-uuid", null).andExpect(status().isBadRequest());
    }
}
