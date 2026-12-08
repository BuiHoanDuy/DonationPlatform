package com.yourname.donation.storage.infrastructure;

import com.yourname.donation.storage.domain.StoredFile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface StoredFileRepository extends JpaRepository<StoredFile, Long> {

    Optional<StoredFile> findByPublicId(UUID publicId);
}
