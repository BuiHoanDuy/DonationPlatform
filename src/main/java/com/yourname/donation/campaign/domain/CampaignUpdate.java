package com.yourname.donation.campaign.domain;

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

/** Bài cập nhật tiến độ hiển thị dạng timeline (CP-08). */
@Entity
@Table(name = "campaign_updates")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CampaignUpdate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "campaign_id", nullable = false)
    private Long campaignId;

    @Column(name = "author_id", nullable = false)
    private Long authorId;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String content;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static CampaignUpdate post(Long campaignId, Long authorId, String title, String content, Instant now) {
        CampaignUpdate update = new CampaignUpdate();
        update.campaignId = campaignId;
        update.authorId = authorId;
        update.title = title;
        update.content = content;
        update.createdAt = now;
        update.updatedAt = now;
        return update;
    }
}
