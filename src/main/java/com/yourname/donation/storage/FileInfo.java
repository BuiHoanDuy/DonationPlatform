package com.yourname.donation.storage;

import java.util.UUID;

/** Thông tin tệp mà module khác được biết (không lộ đường dẫn lưu trữ). */
public record FileInfo(
        long id,
        UUID publicId,
        long uploadedBy,
        String originalName,
        String contentType,
        long sizeBytes,
        FileRefType refType,
        FileVisibility visibility) {
}
