package com.yourname.donation.storage;

import com.yourname.donation.identity.AuthPrincipal;

import java.util.Optional;
import java.util.UUID;

/** Cửa vào công khai của module Storage cho các module khác. */
public interface StorageApi {

    FileInfo upload(String originalName, byte[] content, FileRefType refType, AuthPrincipal uploader);

    Optional<FileInfo> find(UUID publicId);

    Optional<FileInfo> findById(long id);

    /**
     * Xác nhận tệp tồn tại, do chính người này tải lên và đúng loại mong muốn
     * (chặn việc gắn tệp của người khác vào hồ sơ của mình). Sai thì ném NOT_FOUND.
     */
    FileInfo requireOwnedFile(UUID publicId, long ownerId, FileRefType... allowedTypes);
}
