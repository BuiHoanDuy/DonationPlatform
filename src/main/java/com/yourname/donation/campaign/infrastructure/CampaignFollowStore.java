package com.yourname.donation.campaign.infrastructure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Theo dõi chiến dịch (CP-11). Dùng SQL trực tiếp vì chỉ là bảng nối; follow/unfollow đều idempotent. */
@Repository
public class CampaignFollowStore {

    private final JdbcTemplate jdbc;

    public CampaignFollowStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void follow(long userId, long campaignId) {
        jdbc.update("INSERT INTO campaign_follows (user_id, campaign_id) VALUES (?, ?) ON CONFLICT DO NOTHING",
                userId, campaignId);
    }

    public void unfollow(long userId, long campaignId) {
        jdbc.update("DELETE FROM campaign_follows WHERE user_id = ? AND campaign_id = ?", userId, campaignId);
    }

    public java.util.List<Long> followerIds(long campaignId) {
        return jdbc.queryForList("SELECT user_id FROM campaign_follows WHERE campaign_id = ?", Long.class, campaignId);
    }

    public boolean isFollowing(long userId, long campaignId) {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM campaign_follows WHERE user_id = ? AND campaign_id = ?", Integer.class, userId, campaignId);
        return count != null && count > 0;
    }
}
