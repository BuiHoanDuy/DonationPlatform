package com.yourname.donation.expense.infrastructure;

import com.yourname.donation.expense.domain.Disbursement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DisbursementRepository extends JpaRepository<Disbursement, Long> {

    /** Tổng đã yêu cầu/đã duyệt/đã chi (chưa tính yêu cầu bị từ chối): phần quỹ đã "có chủ". */
    @Query("select coalesce(sum(d.amount), 0) from Disbursement d where d.campaignId = :campaignId and d.status <> 'REJECTED'")
    long committedAmount(@Param("campaignId") long campaignId);

    Page<Disbursement> findByCampaignId(Long campaignId, Pageable pageable);
}
