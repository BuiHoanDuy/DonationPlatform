package com.yourname.donation.organizer;

import java.util.UUID;

/** Hồ sơ người tổ chức được duyệt; Notification lắng nghe để gửi thông báo (Task 5). */
public record OrganizerApprovedEvent(UUID organizerPublicId, long userId) {
}
