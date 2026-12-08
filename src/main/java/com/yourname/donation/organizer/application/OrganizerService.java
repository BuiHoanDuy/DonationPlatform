package com.yourname.donation.organizer.application;

import com.yourname.donation.identity.IdentityApi;
import com.yourname.donation.identity.RoleName;
import com.yourname.donation.organizer.OrganizerApi;
import com.yourname.donation.organizer.OrganizerApprovedEvent;
import com.yourname.donation.organizer.OrganizerRejectedEvent;
import com.yourname.donation.organizer.domain.DocumentType;
import com.yourname.donation.organizer.domain.OrganizerDocument;
import com.yourname.donation.organizer.domain.OrganizerProfile;
import com.yourname.donation.organizer.domain.OrganizerStatus;
import com.yourname.donation.organizer.infrastructure.OrganizerDocumentRepository;
import com.yourname.donation.organizer.infrastructure.OrganizerProfileRepository;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import com.yourname.donation.storage.FileInfo;
import com.yourname.donation.storage.FileRefType;
import com.yourname.donation.storage.StorageApi;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class OrganizerService implements OrganizerApi {

    private final OrganizerProfileRepository profiles;
    private final OrganizerDocumentRepository documents;
    private final StorageApi storage;
    private final IdentityApi identity;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public OrganizerService(OrganizerProfileRepository profiles, OrganizerDocumentRepository documents,
                            StorageApi storage, IdentityApi identity, ApplicationEventPublisher events, Clock clock) {
        this.profiles = profiles;
        this.documents = documents;
        this.storage = storage;
        this.identity = identity;
        this.events = events;
        this.clock = clock;
    }

    /** Giấy tờ kèm theo: (loại giấy tờ, publicId của tệp đã tải lên). */
    public record DocumentRef(DocumentType type, UUID fileId) {
    }

    /** Hồ sơ cùng danh sách giấy tờ (đã đổi sang publicId của tệp). */
    public record ProfileView(OrganizerProfile profile, List<DocumentView> documents) {
    }

    public record DocumentView(DocumentType type, UUID fileId) {
    }

    // ---------------------------------------------------------------- người dùng

    /** OR-01. Mỗi người chỉ có một hồ sơ (BR-OR-1); hồ sơ bị từ chối thì được nộp lại (BR-OR-2). */
    @Transactional
    public ProfileView apply(long userId, OrganizerProfile.Details details, List<DocumentRef> docs) {
        List<OrganizerDocument> newDocs = resolveDocuments(userId, docs);
        OrganizerProfile profile = profiles.findByUserId(userId).map(existing -> {
            if (existing.getStatus() != OrganizerStatus.REJECTED) {
                throw new BusinessException(ErrorCode.ORGANIZER_PROFILE_EXISTS);
            }
            existing.resubmit(details);
            return existing;
        }).orElseGet(() -> OrganizerProfile.apply(userId, details));
        profiles.saveAndFlush(profile);
        replaceDocuments(profile, newDocs);
        return view(profile);
    }

    @Transactional(readOnly = true)
    public ProfileView getMine(long userId) {
        return view(profiles.findByUserId(userId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND)));
    }

    /** OR-03. Giấy tờ chỉ thay khi request gửi danh sách mới. */
    @Transactional
    public ProfileView updateMine(long userId, OrganizerProfile.Details details, List<DocumentRef> docs) {
        OrganizerProfile profile = profiles.findByUserId(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (profile.getStatus() == OrganizerStatus.SUSPENDED || profile.getStatus() == OrganizerStatus.REJECTED) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION,
                    "Hồ sơ đang " + profile.getStatus() + " nên không thể sửa");
        }
        boolean replaceDocs = docs != null && !docs.isEmpty();
        List<OrganizerDocument> newDocs = replaceDocs ? resolveDocuments(userId, docs) : List.of();
        boolean backToPending = profile.update(details, replaceDocs);
        if (replaceDocs) {
            replaceDocuments(profile, newDocs);
        }
        if (backToPending) {
            identity.revokeRole(userId, RoleName.ORGANIZER);   // chờ duyệt lại: tạm thời chưa được tạo chiến dịch
        }
        return view(profile);
    }

    /** OR-04: hồ sơ công khai, chỉ của người tổ chức đã được duyệt; không lộ số điện thoại/email liên hệ. */
    @Transactional(readOnly = true)
    public OrganizerProfile getPublic(UUID publicId) {
        return profiles.findByPublicId(publicId).filter(p -> p.getStatus() == OrganizerStatus.APPROVED)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    // ---------------------------------------------------------------- Admin (OR-02)

    @Transactional(readOnly = true)
    public Page<OrganizerProfile> list(OrganizerStatus status, Pageable pageable) {
        return status == null ? profiles.findAll(pageable) : profiles.findByStatus(status, pageable);
    }

    @Transactional(readOnly = true)
    public ProfileView getForAdmin(UUID publicId) {
        return view(find(publicId));
    }

    @Transactional
    public ProfileView approve(UUID publicId, long adminId) {
        OrganizerProfile profile = find(publicId);
        profile.approve(adminId, clock.instant());
        identity.grantRole(profile.getUserId(), RoleName.ORGANIZER);          // BR-OR-3
        events.publishEvent(new OrganizerApprovedEvent(profile.getPublicId(), profile.getUserId()));
        return view(profile);
    }

    @Transactional
    public ProfileView reject(UUID publicId, long adminId, String reason) {
        OrganizerProfile profile = find(publicId);
        profile.reject(adminId, reason, clock.instant());
        events.publishEvent(new OrganizerRejectedEvent(profile.getPublicId(), profile.getUserId(), profile.getRejectReason()));
        return view(profile);
    }

    @Transactional
    public ProfileView suspend(UUID publicId, long adminId) {
        OrganizerProfile profile = find(publicId);
        profile.suspend(adminId, clock.instant());
        identity.revokeRole(profile.getUserId(), RoleName.ORGANIZER);
        return view(profile);
    }

    // ---------------------------------------------------------------- OrganizerApi

    @Override
    @Transactional(readOnly = true)
    public OrganizerInfo requireApprovedOrganizer(long userId) {
        return profiles.findByUserId(userId).filter(p -> p.getStatus().canCreateCampaigns()).map(this::info)
                .orElseThrow(() -> new BusinessException(ErrorCode.ORGANIZER_NOT_APPROVED));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<OrganizerInfo> findById(long organizerId) {
        return profiles.findById(organizerId).map(this::info);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<OrganizerInfo> findByPublicId(UUID publicId) {
        return profiles.findByPublicId(publicId).map(this::info);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<OrganizerInfo> findByUserId(long userId) {
        return profiles.findByUserId(userId).map(this::info);
    }

    // ---------------------------------------------------------------- nội bộ

    private OrganizerInfo info(OrganizerProfile p) {
        return new OrganizerInfo(p.getId(), p.getPublicId(), p.getUserId(), p.getOrganizationName(),
                p.getStatus().canCreateCampaigns());
    }

    private OrganizerProfile find(UUID publicId) {
        return profiles.findByPublicId(publicId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    /** Mỗi giấy tờ phải là tệp ORGANIZER_DOC do chính người nộp tải lên; không dùng được tệp của người khác. */
    private List<OrganizerDocument> resolveDocuments(long userId, List<DocumentRef> docs) {
        if (docs == null || docs.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Cần ít nhất một giấy tờ chứng minh");
        }
        Set<UUID> seen = docs.stream().map(DocumentRef::fileId).collect(Collectors.toSet());
        if (seen.size() != docs.size()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Giấy tờ bị trùng");
        }
        return docs.stream().map(ref -> {
            FileInfo file = storage.requireOwnedFile(ref.fileId(), userId, FileRefType.ORGANIZER_DOC);
            return OrganizerDocument.of(null, ref.type(), file.id(), clock.instant());
        }).toList();
    }

    private void replaceDocuments(OrganizerProfile profile, List<OrganizerDocument> newDocs) {
        documents.deleteByOrganizerId(profile.getId());
        newDocs.forEach(doc -> documents.save(
                OrganizerDocument.of(profile.getId(), doc.getDocType(), doc.getFileId(), clock.instant())));
    }

    private ProfileView view(OrganizerProfile profile) {
        List<DocumentView> docs = documents.findByOrganizerId(profile.getId()).stream()
                .map(d -> new DocumentView(d.getDocType(), publicIdOfFile(d.getFileId()))).toList();
        return new ProfileView(profile, docs);
    }

    private UUID publicIdOfFile(Long fileId) {
        return storage.findById(fileId).map(FileInfo::publicId).orElse(null);
    }
}
