package com.yourname.donation.organizer;

import java.util.Optional;
import java.util.UUID;

/** Cửa vào công khai của module Organizer cho các module khác (Campaign...). */
public interface OrganizerApi {

    /** BR-CP-1: ném ORGANIZER_NOT_APPROVED nếu người dùng chưa có hồ sơ được duyệt (hoặc đang bị tạm ngưng). */
    OrganizerInfo requireApprovedOrganizer(long userId);

    Optional<OrganizerInfo> findById(long organizerId);

    Optional<OrganizerInfo> findByPublicId(UUID publicId);

    Optional<OrganizerInfo> findByUserId(long userId);

    record OrganizerInfo(long id, UUID publicId, long userId, String organizationName, boolean approved) {
    }
}
