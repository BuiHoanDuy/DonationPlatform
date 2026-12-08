package com.yourname.donation.volunteer.application;

import com.yourname.donation.campaign.CampaignApi;
import com.yourname.donation.campaign.CampaignInfo;
import com.yourname.donation.campaign.CampaignStatus;
import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.identity.IdentityApi;
import com.yourname.donation.shared.audit.AuditLogService;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import com.yourname.donation.shared.util.HtmlSanitizer;
import com.yourname.donation.volunteer.VolunteerEvents.VolunteerApprovedEvent;
import com.yourname.donation.volunteer.VolunteerEvents.VolunteerRejectedEvent;
import com.yourname.donation.volunteer.application.VolunteerViews.PositionView;
import com.yourname.donation.volunteer.application.VolunteerViews.RegistrationView;
import com.yourname.donation.volunteer.application.VolunteerViews.Summary;
import com.yourname.donation.volunteer.domain.RegistrationStatus;
import com.yourname.donation.volunteer.domain.VolunteerPosition;
import com.yourname.donation.volunteer.domain.VolunteerRegistration;
import com.yourname.donation.volunteer.infrastructure.VolunteerPositionRepository;
import com.yourname.donation.volunteer.infrastructure.VolunteerRegistrationRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** VL-01..08: vị trí tình nguyện, đăng ký, duyệt, hủy, điểm danh, hồ sơ giờ tình nguyện. */
@Service
public class VolunteerService {

    private final VolunteerPositionRepository positions;
    private final VolunteerRegistrationRepository registrations;
    private final CampaignApi campaigns;
    private final IdentityApi identity;
    private final AuditLogService audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public VolunteerService(VolunteerPositionRepository positions, VolunteerRegistrationRepository registrations,
                            CampaignApi campaigns, IdentityApi identity, AuditLogService audit,
                            ApplicationEventPublisher events, Clock clock) {
        this.positions = positions;
        this.registrations = registrations;
        this.campaigns = campaigns;
        this.identity = identity;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    public record PositionCommand(String title, String description, String requirements, int quantity,
                                  Instant startTime, Instant endTime, String location) {
    }

    // ------------------------------------------------------------------ vị trí (VL-01)

    @Transactional
    public PositionView createPosition(AuthPrincipal user, UUID campaignPublicId, PositionCommand cmd) {
        CampaignInfo campaign = campaigns.findByPublicId(campaignPublicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        requireManager(user, campaign);
        CampaignStatus status = campaign.status();
        if (!campaign.type().acceptsVolunteers()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Chiến dịch này không tuyển tình nguyện viên");
        }
        if (status == CampaignStatus.ENDED || status == CampaignStatus.CLOSED || status == CampaignStatus.SUSPENDED
                || status == CampaignStatus.REJECTED) {
            throw new BusinessException(ErrorCode.CAMPAIGN_NOT_EDITABLE, "Chiến dịch đang " + status + " nên không thêm vị trí");
        }
        VolunteerPosition saved = positions.saveAndFlush(VolunteerPosition.create(campaign.id(), cmd.title().trim(),
                HtmlSanitizer.sanitize(cmd.description()), cmd.requirements(), cmd.quantity(), cmd.startTime(), cmd.endTime(),
                cmd.location(), clock.instant()));
        return positionView(positions.findById(saved.getId()).orElseThrow(), campaign.publicId());
    }

    @Transactional(readOnly = true)
    public List<PositionView> listPositions(UUID campaignPublicId, AuthPrincipal viewer) {
        CampaignInfo campaign = campaigns.findByPublicId(campaignPublicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        boolean manager = viewer != null && (viewer.hasRole("ADMIN") || viewer.userId() == campaign.organizerUserId());
        if (!campaign.status().isPubliclyVisible() && !manager) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return positions.findByCampaignIdOrderByStartTimeAsc(campaign.id()).stream()
                .map(p -> positionView(p, campaign.publicId())).toList();
    }

    // ------------------------------------------------------------------ đăng ký (VL-02, VL-04, VL-05)

    @Transactional
    public RegistrationView register(AuthPrincipal user, long positionId, String phone, String introduction) {
        VolunteerPosition position = positions.findById(positionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        CampaignInfo campaign = campaigns.findById(position.getCampaignId()).orElseThrow();
        if (!campaign.status().acceptsContributions() || !campaign.type().acceptsVolunteers()) {
            throw new BusinessException(ErrorCode.CAMPAIGN_NOT_ACCEPTING);                  // BR-CP-6
        }
        Instant now = clock.instant();
        if (!position.getStartTime().isAfter(now)) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "Hoạt động đã bắt đầu");
        }
        if (registrations.existsByPositionIdAndUserIdAndStatusNotIn(positionId, user.userId(),
                List.of(RegistrationStatus.CANCELLED, RegistrationStatus.REJECTED))) {
            throw new BusinessException(ErrorCode.ALREADY_REGISTERED);                      // BR-VL-1
        }
        if ("FULL".equals(position.getStatus())) {
            throw new BusinessException(ErrorCode.POSITION_FULL);
        }
        if (registrations.hasOverlap(user.userId(), RegistrationStatus.HOLDING_SLOT, position.getStartTime(), position.getEndTime())) {
            throw new BusinessException(ErrorCode.SCHEDULE_CONFLICT);                       // BR-VL-2
        }
        try {
            VolunteerRegistration saved = registrations.saveAndFlush(VolunteerRegistration.create(positionId, user.userId(),
                    phone.trim(), introduction == null || introduction.isBlank() ? null : introduction.trim()));
            return registrationView(saved, position, campaign.publicId(), false);
        } catch (DataIntegrityViolationException e) {                                       // hai đơn cùng lúc: chỉ mục duy nhất chặn
            throw new BusinessException(ErrorCode.ALREADY_REGISTERED);
        }
    }

    /** BR-VL-4: hủy được trước giờ bắt đầu; hủy trong 24 giờ cuối bị ghi nhận hủy muộn. */
    @Transactional
    public RegistrationView cancel(AuthPrincipal user, long registrationId) {
        VolunteerRegistration reg = registrations.findById(registrationId)
                .filter(r -> r.getUserId().equals(user.userId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        VolunteerPosition position = positions.findById(reg.getPositionId()).orElseThrow();
        boolean wasApproved = reg.getStatus() == RegistrationStatus.APPROVED;
        reg.cancel(position.getStartTime(), clock.instant());
        if (wasApproved) {
            positions.releaseSeat(position.getId());                                        // trả chỗ cho người khác
        }
        return registrationView(reg, position, campaignPublicId(position), false);
    }

    // ------------------------------------------------------------------ người tổ chức (VL-03, VL-07)

    @Transactional(readOnly = true)
    public List<RegistrationView> listRegistrations(AuthPrincipal user, long positionId) {
        VolunteerPosition position = positions.findById(positionId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        CampaignInfo campaign = campaigns.findById(position.getCampaignId()).orElseThrow();
        requireManager(user, campaign);
        return registrations.findByPositionIdOrderByCreatedAtAsc(positionId).stream()
                .map(r -> registrationView(r, position, campaign.publicId(), true)).toList();
    }

    /** Duyệt và giữ chỗ trong MỘT transaction bằng UPDATE có điều kiện: không bao giờ duyệt vượt số lượng (BR-VL-3). */
    @Transactional
    public RegistrationView approve(AuthPrincipal user, long registrationId) {
        VolunteerRegistration reg = loadManaged(user, registrationId);
        VolunteerPosition position = positions.findById(reg.getPositionId()).orElseThrow();
        reg.approve(user.userId(), clock.instant());
        if (positions.reserveSeat(position.getId()) == 0) {
            throw new BusinessException(ErrorCode.POSITION_FULL);                           // rollback: đơn vẫn PENDING
        }
        events.publishEvent(new VolunteerApprovedEvent(reg.getUserId(), position.getTitle(), position.getStartTime()));
        return registrationView(reg, position, campaignPublicId(position), true);
    }

    @Transactional
    public RegistrationView reject(AuthPrincipal user, long registrationId, String reason) {
        VolunteerRegistration reg = loadManaged(user, registrationId);
        VolunteerPosition position = positions.findById(reg.getPositionId()).orElseThrow();
        reg.reject(user.userId(), reason, clock.instant());
        events.publishEvent(new VolunteerRejectedEvent(reg.getUserId(), position.getTitle(), reg.getRejectReason()));
        return registrationView(reg, position, campaignPublicId(position), true);
    }

    /** VL-07/08: điểm danh; có mặt thì ghi giờ (mặc định bằng thời lượng của vị trí). */
    @Transactional
    public RegistrationView checkIn(AuthPrincipal user, long registrationId, boolean attended, BigDecimal hours) {
        VolunteerRegistration reg = loadManaged(user, registrationId);
        VolunteerPosition position = positions.findById(reg.getPositionId()).orElseThrow();
        BigDecimal recorded = null;
        if (attended) {
            recorded = hours != null ? hours : BigDecimal.valueOf(position.duration().toMinutes())
                    .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
            if (recorded.signum() < 0 || recorded.compareTo(BigDecimal.valueOf(24)) > 0) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Số giờ phải từ 0 đến 24");
            }
        }
        reg.checkIn(attended, recorded, position.getStartTime(), clock.instant());
        audit.record(user.userId(), attended ? "VOLUNTEER_ATTENDED" : "VOLUNTEER_ABSENT", "VOLUNTEER_REGISTRATION",
                String.valueOf(registrationId), null, Map.of("hours", recorded == null ? 0 : recorded));
        return registrationView(reg, position, campaignPublicId(position), true);
    }

    /** VL-11: xuất danh sách TNV ra CSV (mở được bằng Excel). Ô bắt đầu bằng = + - @ bị vô hiệu hóa để chống CSV injection. */
    @Transactional(readOnly = true)
    public String exportCsv(AuthPrincipal user, long positionId) {
        StringBuilder csv = new StringBuilder("﻿STT,Họ tên,Email,Số điện thoại,Trạng thái,Giờ tình nguyện,Hủy muộn\n");
        int index = 1;
        for (RegistrationView r : listRegistrations(user, positionId)) {
            csv.append(index++).append(',').append(cell(r.volunteerName())).append(',').append(cell(r.volunteerEmail()))
                    .append(',').append(cell(r.contactPhone())).append(',').append(r.status()).append(',')
                    .append(r.volunteerHours() == null ? "" : r.volunteerHours().toPlainString()).append(',')
                    .append(r.lateCancelled() ? "Có" : "Không").append('\n');
        }
        return csv.toString();
    }

    // ------------------------------------------------------------------ tình nguyện viên (VL-06, VL-08)

    @Transactional(readOnly = true)
    public Page<RegistrationView> mine(AuthPrincipal user, int page, int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 50), Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        return registrations.findByUserId(user.userId(), pageable).map(r -> {
            VolunteerPosition position = positions.findById(r.getPositionId()).orElseThrow();
            return registrationView(r, position, campaignPublicId(position), false);
        });
    }

    @Transactional(readOnly = true)
    public Summary summary(AuthPrincipal user) {
        return new Summary(registrations.totalHours(user.userId()),
                registrations.countByUserIdAndStatus(user.userId(), RegistrationStatus.ATTENDED),
                registrations.countByUserIdAndStatus(user.userId(), RegistrationStatus.APPROVED));
    }

    // ------------------------------------------------------------------ nội bộ

    private VolunteerRegistration loadManaged(AuthPrincipal user, long registrationId) {
        VolunteerRegistration reg = registrations.findById(registrationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        VolunteerPosition position = positions.findById(reg.getPositionId()).orElseThrow();
        requireManager(user, campaigns.findById(position.getCampaignId()).orElseThrow());
        return reg;
    }

    /** Chủ chiến dịch hoặc Admin. Người khác nhận 404 để không lộ đơn đăng ký có tồn tại. */
    private static void requireManager(AuthPrincipal user, CampaignInfo campaign) {
        boolean ok = user != null && (user.hasRole("ADMIN") || user.userId() == campaign.organizerUserId());
        if (!ok) {
            throw new BusinessException(campaign.status().isPubliclyVisible() ? ErrorCode.FORBIDDEN : ErrorCode.NOT_FOUND);
        }
    }

    private UUID campaignPublicId(VolunteerPosition position) {
        return campaigns.findById(position.getCampaignId()).map(CampaignInfo::publicId).orElse(null);
    }

    private PositionView positionView(VolunteerPosition p, UUID campaignPublicId) {
        return new PositionView(p.getId(), campaignPublicId, p.getTitle(), p.getDescription(), p.getRequirements(),
                p.getQuantity(), positions.approvedCountOf(p.getId()), p.getStartTime(), p.getEndTime(), p.getLocation(),
                p.getStatus() == null ? "OPEN" : p.getStatus());
    }

    private RegistrationView registrationView(VolunteerRegistration r, VolunteerPosition p, UUID campaignPublicId, boolean withVolunteer) {
        var volunteer = withVolunteer ? identity.findUser(r.getUserId()).orElse(null) : null;
        return new RegistrationView(r.getId(), p.getId(), p.getTitle(), campaignPublicId,
                volunteer == null ? null : volunteer.fullName(), volunteer == null ? null : volunteer.email(),
                r.getContactPhone(), r.getIntroduction(), r.getStatus().name(), r.getRejectReason(), r.isLateCancelled(),
                r.getVolunteerHours(), p.getStartTime(), r.getCreatedAt());
    }

    private static String cell(String value) {
        if (value == null) {
            return "";
        }
        String safe = value.replace("\"", "\"\"");
        if (!safe.isEmpty() && Set.of('=', '+', '-', '@', '\t', '\r').contains(safe.charAt(0))) {
            safe = "'" + safe;                          // vô hiệu hóa công thức khi mở bằng Excel
        }
        return "\"" + safe + "\"";
    }
}
