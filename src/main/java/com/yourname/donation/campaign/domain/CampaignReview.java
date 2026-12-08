package com.yourname.donation.campaign.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Lịch sử kiểm duyệt chiến dịch; từ chối/yêu cầu sửa bắt buộc có lý do (ràng buộc ở cả DB). */
@Entity
@Table(name = "campaign_reviews")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CampaignReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "campaign_id", nullable = false)
    private Long campaignId;

    @Column(name = "reviewer_id", nullable = false)
    private Long reviewerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReviewDecision decision;

    private String comment;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static CampaignReview of(Long campaignId, Long reviewerId, ReviewDecision decision, String comment, Instant now) {
        CampaignReview review = new CampaignReview();
        review.campaignId = campaignId;
        review.reviewerId = reviewerId;
        review.decision = decision;
        review.comment = comment;
        review.createdAt = now;
        return review;
    }
}
