package com.yourname.donation.donation.infrastructure;

import com.yourname.donation.donation.DonationStatus;
import com.yourname.donation.donation.domain.Donation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DonationRepository extends JpaRepository<Donation, Long>, JpaSpecificationExecutor<Donation> {

    Optional<Donation> findByPublicId(UUID publicId);

    Page<Donation> findByCampaignIdAndStatus(Long campaignId, DonationStatus status, Pageable pageable);

    List<Donation> findByStatusAndExpiresAtBefore(DonationStatus status, Instant cutoff);

    interface TopDonorRow {
        String getName();

        Long getTotal();

        Long getCount();
    }

    /** Top nhà hảo tâm theo tổng tiền; bỏ qua khoản ẩn danh (không thể gộp theo người). Gộp theo tài khoản hoặc email. */
    @Query(nativeQuery = true, value = """
            SELECT max(donor_name) AS name, sum(amount) AS total, count(*) AS count
            FROM donations
            WHERE campaign_id = :campaignId AND status = 'SUCCESS' AND is_anonymous = false
            GROUP BY coalesce(user_id::text, lower(donor_email))
            ORDER BY total DESC, name ASC
            LIMIT :limit""")
    List<TopDonorRow> topDonors(@Param("campaignId") long campaignId, @Param("limit") int limit);
}
