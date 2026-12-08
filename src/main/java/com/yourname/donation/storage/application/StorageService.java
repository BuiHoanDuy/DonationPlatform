package com.yourname.donation.storage.application;

import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import com.yourname.donation.storage.FileInfo;
import com.yourname.donation.storage.FileRefType;
import com.yourname.donation.storage.FileVisibility;
import com.yourname.donation.storage.StorageApi;
import com.yourname.donation.storage.domain.FileSignature;
import com.yourname.donation.storage.domain.FileValidator;
import com.yourname.donation.storage.domain.StoredFile;
import com.yourname.donation.storage.infrastructure.FileStorage;
import com.yourname.donation.storage.infrastructure.StoredFileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Service
public class StorageService implements StorageApi {

    private final StoredFileRepository files;
    private final FileStorage storage;
    private final Clock clock;

    public StorageService(StoredFileRepository files, FileStorage storage, Clock clock) {
        this.files = files;
        this.storage = storage;
        this.clock = clock;
    }

    @Override
    @Transactional
    public FileInfo upload(String originalName, byte[] content, FileRefType refType, AuthPrincipal uploader) {
        if (!refType.userUploadable() && !uploader.hasRole("ADMIN")) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        FileSignature signature = FileValidator.validate(content, refType.allowsPdf());
        String storedName = UUID.randomUUID() + signature.extension();
        storage.store(storedName, content);
        try {
            StoredFile saved = files.saveAndFlush(StoredFile.create(uploader.userId(),
                    FileValidator.sanitizeFileName(originalName), storedName, signature, content.length, refType,
                    sha256(content), clock.instant()));
            return toInfo(saved);
        } catch (RuntimeException e) {
            storage.delete(storedName);     // không để lại tệp mồ côi nếu ghi DB lỗi
            throw e;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<FileInfo> find(UUID publicId) {
        return files.findByPublicId(publicId).filter(file -> !file.isDeleted()).map(StorageService::toInfo);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<FileInfo> findById(long id) {
        return files.findById(id).filter(file -> !file.isDeleted()).map(StorageService::toInfo);
    }

    @Override
    @Transactional(readOnly = true)
    public FileInfo requireOwnedFile(UUID publicId, long ownerId, FileRefType... allowedTypes) {
        StoredFile file = files.findByPublicId(publicId).filter(f -> !f.isDeleted())
                .filter(f -> f.getUploadedBy() != null && f.getUploadedBy() == ownerId)
                .filter(f -> Arrays.asList(allowedTypes).contains(f.getRefType()))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy tệp " + publicId));
        return toInfo(file);
    }

    /** Tệp riêng tư chỉ chủ sở hữu và Admin xem được; người khác nhận 404 để không lộ tệp có tồn tại. */
    @Transactional(readOnly = true)
    public FileDownload download(UUID publicId, AuthPrincipal viewer) {
        StoredFile file = files.findByPublicId(publicId).filter(f -> !f.isDeleted())
                .filter(f -> canView(f, viewer))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        return new FileDownload(toInfo(file), storage.load(file.getStoragePath()));
    }

    private boolean canView(StoredFile file, AuthPrincipal viewer) {
        if (file.getVisibility() == FileVisibility.PUBLIC) {
            return true;
        }
        return viewer != null
                && (viewer.hasRole("ADMIN") || (file.getUploadedBy() != null && file.getUploadedBy() == viewer.userId()));
    }

    private static FileInfo toInfo(StoredFile file) {
        return new FileInfo(file.getId(), file.getPublicId(), file.getUploadedBy() == null ? 0 : file.getUploadedBy(),
                file.getOriginalName(), file.getContentType(), file.getSizeBytes(), file.getRefType(), file.getVisibility());
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public record FileDownload(FileInfo info, byte[] content) {
    }
}
