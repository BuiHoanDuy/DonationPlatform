package com.yourname.donation.interaction.domain;

import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Bình luận trên chiến dịch (trả lời một cấp). Bị ẩn thì giữ lại để hiển thị thông báo, không xóa cứng (BR-IN-2). */
@Entity
@Table(name = "comments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Comment {

    public static final String VISIBLE = "VISIBLE";
    public static final String HIDDEN = "HIDDEN";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "campaign_id", nullable = false, updatable = false)
    private Long campaignId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "parent_id", updatable = false)
    private Long parentId;

    @Column(nullable = false)
    private String content;

    @Column(nullable = false)
    private String status = VISIBLE;

    @Column(name = "hidden_by")
    private Long hiddenBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public static Comment create(Long campaignId, Long userId, Long parentId, String content, Instant now) {
        Comment c = new Comment();
        c.campaignId = campaignId;
        c.userId = userId;
        c.parentId = parentId;
        c.content = content;
        c.createdAt = now;
        c.updatedAt = now;
        return c;
    }

    public void edit(String newContent, Instant now) {
        if (isDeleted() || isHidden()) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "Bình luận không còn sửa được");
        }
        content = newContent;
        updatedAt = now;
    }

    public void delete(Instant now) {
        deletedAt = now;
    }

    public void hide(Long adminId, Instant now) {
        status = HIDDEN;
        hiddenBy = adminId;
        updatedAt = now;
    }

    public boolean isHidden() {
        return HIDDEN.equals(status);
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }
}
