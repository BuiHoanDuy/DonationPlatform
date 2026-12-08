package com.yourname.donation.storage.api;

import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.storage.FileInfo;
import com.yourname.donation.storage.FileRefType;
import com.yourname.donation.storage.application.StorageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/files")
@Tag(name = "Files", description = "Tải lên và xem tệp (FS-01, FS-02)")
public class FileController {

    private final StorageService storageService;

    public FileController(StorageService storageService) {
        this.storageService = storageService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Tải tệp lên; loại tệp được xác định theo nội dung, tối đa 5MB")
    public ResponseEntity<FileResponse> upload(@AuthenticationPrincipal AuthPrincipal principal,
                                               @RequestParam("file") MultipartFile file,
                                               @RequestParam FileRefType refType) throws IOException {
        FileInfo info = storageService.upload(file.getOriginalFilename(), file.getBytes(), refType, principal);
        return ResponseEntity.status(HttpStatus.CREATED).body(FileResponse.from(info));
    }

    @GetMapping("/{publicId}")
    @Operation(summary = "Xem tệp: tệp công khai ai cũng xem được, tệp riêng tư chỉ chủ sở hữu và Admin")
    public ResponseEntity<byte[]> download(@PathVariable UUID publicId, @AuthenticationPrincipal AuthPrincipal viewer) {
        var download = storageService.download(publicId, viewer);
        FileInfo info = download.info();
        boolean isImage = info.contentType().startsWith("image/");
        var response = ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(info.contentType()))
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .header(HttpHeaders.CONTENT_DISPOSITION, (isImage ? ContentDisposition.inline() : ContentDisposition.attachment())
                        .filename(info.originalName(), StandardCharsets.UTF_8).build().toString());
        response = info.visibility() == com.yourname.donation.storage.FileVisibility.PUBLIC
                ? response.cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePublic())
                : response.cacheControl(CacheControl.noStore());
        return response.body(download.content());
    }
}
