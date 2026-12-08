package com.yourname.donation.storage.domain;

import com.yourname.donation.storage.FileRefType;
import com.yourname.donation.storage.FileVisibility;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "files")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StoredFile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId = UUID.randomUUID();

    @Column(name = "uploaded_by")
    private Long uploadedBy;

    @Column(name = "original_name", nullable = false)
    private String originalName;

    @Column(name = "stored_name", nullable = false)
    private String storedName;

    @Column(name = "content_type", nullable = false)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "storage_type", nullable = false)
    private String storageType = "LOCAL";

    @Column(name = "storage_path", nullable = false)
    private String storagePath;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FileVisibility visibility;

    @Enumerated(EnumType.STRING)
    @Column(name = "ref_type")
    private FileRefType refType;

    @Column(name = "checksum_sha256")
    private String checksumSha256;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public static StoredFile create(Long uploadedBy, String originalName, String storedName, FileSignature signature,
                                    long sizeBytes, FileRefType refType, String checksum, Instant now) {
        StoredFile file = new StoredFile();
        file.uploadedBy = uploadedBy;
        file.originalName = originalName;
        file.storedName = storedName;
        file.contentType = signature.contentType();
        file.sizeBytes = sizeBytes;
        file.storagePath = storedName;
        file.visibility = refType.visibility();
        file.refType = refType;
        file.checksumSha256 = checksum;
        file.createdAt = now;
        return file;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }
}
