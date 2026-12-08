package com.yourname.donation.interaction.application;

import com.yourname.donation.campaign.CampaignApi;
import com.yourname.donation.campaign.CampaignInfo;
import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.identity.IdentityApi;
import com.yourname.donation.interaction.domain.Comment;
import com.yourname.donation.interaction.infrastructure.CommentRepository;
import com.yourname.donation.shared.audit.AuditLogService;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** IN-01, IN-02: bình luận trên chiến dịch, trả lời một cấp, giới hạn 5 bình luận/phút/người (BR-IN-1). */
@Service
public class CommentService {

    public static final int MAX_PER_MINUTE = 5;
    public static final String HIDDEN_PLACEHOLDER = "Bình luận đã bị ẩn bởi quản trị viên";

    public record CommentView(Long id, String authorName, String content, boolean hidden, Instant createdAt,
                              Instant updatedAt, List<CommentView> replies) {
    }

    private final CommentRepository comments;
    private final CampaignApi campaigns;
    private final IdentityApi identity;
    private final AuditLogService audit;
    private final Clock clock;

    public CommentService(CommentRepository comments, CampaignApi campaigns, IdentityApi identity, AuditLogService audit, Clock clock) {
        this.comments = comments;
        this.campaigns = campaigns;
        this.identity = identity;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public CommentView create(AuthPrincipal user, UUID campaignPublicId, String content, Long parentId) {
        CampaignInfo campaign = campaigns.findByPublicId(campaignPublicId).filter(c -> c.status().isPubliclyVisible())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        Instant now = clock.instant();
        if (comments.countByUserIdAndCreatedAtAfter(user.userId(), now.minus(Duration.ofMinutes(1))) >= MAX_PER_MINUTE) {
            throw new BusinessException(ErrorCode.RATE_LIMITED);
        }
        if (parentId != null) {
            Comment parent = comments.findById(parentId).filter(p -> !p.isDeleted() && p.getCampaignId().equals(campaign.id()))
                    .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy bình luận cần trả lời"));
            if (parent.getParentId() != null) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Chỉ được trả lời bình luận gốc (tối đa một cấp)");
            }
        }
        return toView(comments.save(Comment.create(campaign.id(), user.userId(), parentId, content.trim(), now)), List.of());
    }

    @Transactional
    public CommentView edit(AuthPrincipal user, long commentId, String content) {
        Comment comment = ownComment(user, commentId);
        comment.edit(content.trim(), clock.instant());
        return toView(comment, List.of());
    }

    @Transactional
    public void delete(AuthPrincipal user, long commentId) {
        ownComment(user, commentId).delete(clock.instant());
    }

    /** Admin ẩn bình luận vi phạm; nội dung vẫn lưu để đối chiếu nhưng không hiển thị ra ngoài. */
    @Transactional
    public void hide(long adminId, long commentId) {
        Comment comment = comments.findById(commentId).filter(c -> !c.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        comment.hide(adminId, clock.instant());
        audit.record(adminId, "COMMENT_HIDDEN", "COMMENT", String.valueOf(commentId), null, Map.of("campaignId", comment.getCampaignId()));
    }

    @Transactional(readOnly = true)
    public Page<CommentView> list(UUID campaignPublicId, AuthPrincipal viewer, int page, int size) {
        CampaignInfo campaign = campaigns.findByPublicId(campaignPublicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        boolean privileged = viewer != null && (viewer.hasRole("ADMIN") || viewer.userId() == campaign.organizerUserId());
        if (!campaign.status().isPubliclyVisible() && !privileged) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 50), Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        Page<Comment> roots = comments.findByCampaignIdAndParentIdIsNullAndDeletedAtIsNull(campaign.id(), pageable);
        Map<Long, List<Comment>> replies = comments.findByParentIdInAndDeletedAtIsNullOrderByCreatedAtAsc(
                roots.getContent().stream().map(Comment::getId).toList()).stream().collect(Collectors.groupingBy(Comment::getParentId));
        return roots.map(root -> toView(root, replies.getOrDefault(root.getId(), List.of())));
    }

    /** Chỉ chủ bình luận được sửa/xóa; người khác nhận 404. */
    private Comment ownComment(AuthPrincipal user, long id) {
        return comments.findById(id).filter(c -> !c.isDeleted() && c.getUserId().equals(user.userId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private CommentView toView(Comment c, List<Comment> replies) {
        String author = identity.findUser(c.getUserId()).map(IdentityApi.UserSummary::fullName).orElse("Người dùng");
        return new CommentView(c.getId(), author, c.isHidden() ? HIDDEN_PLACEHOLDER : c.getContent(), c.isHidden(),
                c.getCreatedAt(), c.getUpdatedAt(), replies.stream().map(r -> toView(r, List.of())).toList());
    }
}
