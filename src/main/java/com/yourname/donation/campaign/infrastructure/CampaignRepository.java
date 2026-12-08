package com.yourname.donation.campaign.infrastructure;

import com.yourname.donation.campaign.CampaignStatus;
import com.yourname.donation.campaign.domain.Campaign;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CampaignRepository extends JpaRepository<Campaign, Long> {

    Optional<Campaign> findByPublicIdAndDeletedAtIsNull(UUID publicId);

    Optional<Campaign> findBySlugAndDeletedAtIsNull(String slug);

    Page<Campaign> findByOrganizerIdAndDeletedAtIsNull(Long organizerId, Pageable pageable);

    Page<Campaign> findByDeletedAtIsNull(Pageable pageable);

    Page<Campaign> findByStatusAndDeletedAtIsNull(CampaignStatus status, Pageable pageable);

    Page<Campaign> findByFeaturedTrueAndStatusAndDeletedAtIsNull(CampaignStatus status, Pageable pageable);

    List<Campaign> findByStatusAndStartDateLessThanEqualAndDeletedAtIsNull(CampaignStatus status, LocalDate date);

    List<Campaign> findByStatusInAndEndDateBeforeAndDeletedAtIsNull(Collection<CampaignStatus> statuses, LocalDate date);

    // Các số liệu tiền/lượt xem chỉ đổi bằng UPDATE nguyên tử ở DB, an toàn khi nhiều request đồng thời (BR-DN-7).

    @Modifying
    @Query(nativeQuery = true, value = """
            UPDATE campaigns SET raised_amount = raised_amount + :amount, donation_count = donation_count + :count,
                   updated_at = now() WHERE id = :id""")
    int addRaised(@Param("id") long id, @Param("amount") long amount, @Param("count") int count);

    @Modifying
    @Query(nativeQuery = true, value = """
            UPDATE campaigns SET disbursed_amount = disbursed_amount + :amount, updated_at = now() WHERE id = :id""")
    int addDisbursed(@Param("id") long id, @Param("amount") long amount);

    @Query(nativeQuery = true, value = "SELECT id FROM campaigns WHERE id = :id FOR UPDATE")
    Long lockById(@Param("id") long id);

    @Modifying
    @Query(nativeQuery = true, value = "UPDATE campaigns SET view_count = view_count + 1 WHERE id = :id")
    int incrementViewCount(@Param("id") long id);
}
