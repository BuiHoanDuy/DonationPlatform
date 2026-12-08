package com.yourname.donation.storage.api;

import com.yourname.donation.storage.FileInfo;

import java.util.UUID;

public record FileResponse(UUID publicId, String originalName, String contentType, long sizeBytes,
                           String refType, String visibility, String url) {

    public static FileResponse from(FileInfo info) {
        return new FileResponse(info.publicId(), info.originalName(), info.contentType(), info.sizeBytes(),
                info.refType().name(), info.visibility().name(), "/api/v1/files/" + info.publicId());
    }
}
