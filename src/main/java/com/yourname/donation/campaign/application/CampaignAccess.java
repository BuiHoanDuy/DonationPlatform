package com.yourname.donation.campaign.application;

import com.yourname.donation.campaign.domain.Campaign;
import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.organizer.OrganizerApi;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.springframework.stereotype.Component;

/** Quyết định ai là chủ chiến dịch (chống IDOR). Quyền theo hồ sơ người tổ chức trong DB, không theo claim trong token. */
@Component
public class CampaignAccess {

    private final OrganizerApi organizers;

    public CampaignAccess(OrganizerApi organizers) {
        this.organizers = organizers;
    }

    public boolean isOwner(AuthPrincipal user, Campaign campaign) {
        return user != null && organizers.findByUserId(user.userId())
                .map(org -> org.id() == campaign.getOrganizerId()).orElse(false);
    }

    /** Chủ chiến dịch hoặc Admin: xem được cả chiến dịch chưa công khai. */
    public boolean isPrivileged(AuthPrincipal user, Campaign campaign) {
        return user != null && (user.hasRole("ADMIN") || isOwner(user, campaign));
    }

    /**
     * Chặn thao tác của người không phải chủ. Chiến dịch chưa công khai trả 404 (không lộ sự tồn tại),
     * chiến dịch đã công khai trả 403.
     */
    public void requireOwner(AuthPrincipal user, Campaign campaign) {
        if (isOwner(user, campaign)) {
            return;
        }
        throw new BusinessException(campaign.getStatus().isPubliclyVisible() ? ErrorCode.FORBIDDEN : ErrorCode.NOT_FOUND);
    }
}
