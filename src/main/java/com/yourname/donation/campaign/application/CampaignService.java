package com.yourname.donation.campaign.application;

import com.yourname.donation.campaign.CampaignEvents.CampaignEndedEvent;
import com.yourname.donation.campaign.CampaignEvents.CampaignSubmittedEvent;
import com.yourname.donation.campaign.CampaignEvents.CampaignUpdatePostedEvent;
import com.yourname.donation.campaign.CampaignStatus;
import com.yourname.donation.campaign.application.CampaignViews.UpdateView;
import com.yourname.donation.campaign.domain.Campaign;
import com.yourname.donation.campaign.domain.CampaignUpdate;
import com.yourname.donation.campaign.infrastructure.CampaignFollowStore;
import com.yourname.donation.campaign.infrastructure.CampaignRepository;
import com.yourname.donation.campaign.infrastructure.CampaignUpdateRepository;
import com.yourname.donation.campaign.infrastructure.CategoryRepository;
import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.identity.IdentityApi;
import com.yourname.donation.organizer.OrganizerApi;
import com.yourname.donation.organizer.OrganizerApi.OrganizerInfo;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import com.yourname.donation.shared.util.BusinessCalendar;
import com.yourname.donation.shared.util.HtmlSanitizer;
import com.yourname.donation.shared.util.SlugGenerator;
import com.yourname.donation.storage.FileRefType;
import com.yourname.donation.storage.StorageApi;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

/** Các thao tác của người tổ chức trên chiến dịch của mình: CP-01..03, CP-06, CP-08, CP-11. */
@Service
public class CampaignService {

    private final CampaignRepository campaigns;
    private final CategoryRepository categories;
    private final CampaignUpdateRepository updates;
    private final CampaignFollowStore follows;
    private final CampaignAccess access;
    private final CampaignAssembler assembler;
    private final OrganizerApi organizers;
    private final IdentityApi identity;
    private final StorageApi storage;
    private final ApplicationEventPublisher events;
    private final BusinessCalendar calendar;
    private final Clock clock;

    public CampaignService(CampaignRepository campaigns, CategoryRepository categories, CampaignUpdateRepository updates,
                           CampaignFollowStore follows, CampaignAccess access, CampaignAssembler assembler,
                           OrganizerApi organizers, IdentityApi identity, StorageApi storage,
                           ApplicationEventPublisher events, BusinessCalendar calendar, Clock clock) {
        this.campaigns = campaigns;
        this.categories = categories;
        this.updates = updates;
        this.follows = follows;
        this.access = access;
        this.assembler = assembler;
        this.organizers = organizers;
        this.identity = identity;
        this.storage = storage;
        this.events = events;
        this.calendar = calendar;
        this.clock = clock;
    }

    /** CP-01. BR-CP-1: phải là người tổ chức đã duyệt; BR-ID-3: phải xác thực email. */
    @Transactional
    public Campaign create(AuthPrincipal user, CampaignCommand command) {
        OrganizerInfo organizer = organizers.requireApprovedOrganizer(user.userId());
        boolean verified = identity.findUser(user.userId()).map(IdentityApi.UserSummary::emailVerified).orElse(false);
        if (!verified) {
            throw new BusinessException(ErrorCode.EMAIL_NOT_VERIFIED);
        }
        Campaign campaign = Campaign.create(organizer.id(), SlugGenerator.generate(command.title()),
                toContent(user.userId(), command));
        return campaigns.saveAndFlush(campaign);
    }

    /** CP-02. Phạm vi sửa phụ thuộc trạng thái (xem Campaign.edit). */
    @Transactional
    public Campaign update(AuthPrincipal user, UUID publicId, CampaignCommand command) {
        Campaign campaign = loadOwned(user, publicId);
        campaign.edit(toContent(user.userId(), command));
        return campaign;
    }

    /** CP-03 */
    @Transactional
    public Campaign submit(AuthPrincipal user, UUID publicId) {
        Campaign campaign = loadOwned(user, publicId);
        campaign.submit();
        events.publishEvent(new CampaignSubmittedEvent(campaign.getPublicId(), user.userId(), campaign.getTitle()));
        return campaign;
    }

    @Transactional
    public Campaign pause(AuthPrincipal user, UUID publicId) {
        Campaign campaign = loadOwned(user, publicId);
        campaign.pause();
        return campaign;
    }

    @Transactional
    public Campaign resume(AuthPrincipal user, UUID publicId) {
        Campaign campaign = loadOwned(user, publicId);
        campaign.resume();
        return campaign;
    }

    /** Đóng sớm: ACTIVE/PAUSED -> ENDED, bắt đầu tính hạn 30 ngày nộp báo cáo chi tiêu (BR-CP-9). */
    @Transactional
    public Campaign close(AuthPrincipal user, UUID publicId) {
        Campaign campaign = loadOwned(user, publicId);
        campaign.end(calendar.today());
        events.publishEvent(new CampaignEndedEvent(campaign.getPublicId(), user.userId(), campaign.getTitle(),
                campaign.getReportDeadline()));
        return campaign;
    }

    /** BR-CP-8: chiến dịch đã có tiền quyên góp không được xóa. */
    @Transactional
    public void delete(AuthPrincipal user, UUID publicId) {
        loadOwned(user, publicId).softDelete();
    }

    /** CP-08 */
    @Transactional
    public UpdateView postUpdate(AuthPrincipal user, UUID publicId, String title, String content) {
        Campaign campaign = loadOwned(user, publicId);
        CampaignStatus status = campaign.getStatus();
        if (status != CampaignStatus.ACTIVE && status != CampaignStatus.PAUSED
                && status != CampaignStatus.ENDED && status != CampaignStatus.CLOSED) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION,
                    "Chỉ đăng cập nhật khi chiến dịch đã bắt đầu (hiện là " + status + ")");
        }
        CampaignUpdate saved = updates.save(CampaignUpdate.post(campaign.getId(), user.userId(), title.trim(),
                HtmlSanitizer.sanitize(content), clock.instant()));
        events.publishEvent(new CampaignUpdatePostedEvent(campaign.getPublicId(), campaign.getTitle(), saved.getTitle()));
        return toView(saved);
    }

    @Transactional(readOnly = true)
    public Page<UpdateView> listUpdates(UUID publicId, AuthPrincipal viewer, Pageable pageable) {
        Campaign campaign = visibleTo(viewer, publicId);
        return updates.findByCampaignId(campaign.getId(), pageable).map(CampaignService::toView);
    }

    /** CP-11. Idempotent: theo dõi hai lần vẫn chỉ có một bản ghi. */
    @Transactional
    public void follow(AuthPrincipal user, UUID publicId) {
        follows.follow(user.userId(), visibleTo(user, publicId).getId());
    }

    @Transactional
    public void unfollow(AuthPrincipal user, UUID publicId) {
        follows.unfollow(user.userId(), visibleTo(user, publicId).getId());
    }

    @Transactional(readOnly = true)
    public Page<Campaign> mine(AuthPrincipal user, Pageable pageable) {
        OrganizerInfo organizer = organizers.findByUserId(user.userId())
                .orElseThrow(() -> new BusinessException(ErrorCode.ORGANIZER_NOT_APPROVED));
        return campaigns.findByOrganizerIdAndDeletedAtIsNull(organizer.id(), pageable);
    }

    // ------------------------------------------------------------------ nội bộ

    private Campaign loadOwned(AuthPrincipal user, UUID publicId) {
        Campaign campaign = campaigns.findByPublicIdAndDeletedAtIsNull(publicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        access.requireOwner(user, campaign);
        return campaign;
    }

    private Campaign visibleTo(AuthPrincipal viewer, UUID publicId) {
        Campaign campaign = campaigns.findByPublicIdAndDeletedAtIsNull(publicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (!campaign.getStatus().isPubliclyVisible() && !access.isPrivileged(viewer, campaign)) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return campaign;
    }

    private Campaign.Content toContent(long userId, CampaignCommand c) {
        if (!categories.existsByIdAndActiveTrue(c.categoryId())) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Danh mục không tồn tại hoặc đã ngừng sử dụng");
        }
        Long coverId = c.coverFileId() == null ? null
                : storage.requireOwnedFile(c.coverFileId(), userId, FileRefType.CAMPAIGN_COVER).id();
        return new Campaign.Content(c.title().trim(), c.shortDescription().trim(), HtmlSanitizer.sanitize(c.description()),
                c.categoryId(), c.type(), coverId, blankToNull(c.province()), blankToNull(c.address()), c.goalAmount(),
                blankToNull(HtmlSanitizer.sanitize(c.beneficiaryInfo())), c.startDate(), c.endDate());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static UpdateView toView(CampaignUpdate u) {
        return new UpdateView(u.getId(), u.getTitle(), u.getContent(), u.getCreatedAt());
    }
}
