package com.yourname.donation.organizer.infrastructure;

import com.yourname.donation.organizer.domain.OrganizerProfile;
import com.yourname.donation.organizer.domain.OrganizerStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface OrganizerProfileRepository extends JpaRepository<OrganizerProfile, Long> {

    Optional<OrganizerProfile> findByUserId(Long userId);

    Optional<OrganizerProfile> findByPublicId(UUID publicId);

    Page<OrganizerProfile> findByStatus(OrganizerStatus status, Pageable pageable);
}
