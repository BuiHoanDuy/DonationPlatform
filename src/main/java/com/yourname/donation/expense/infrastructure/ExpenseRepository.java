package com.yourname.donation.expense.infrastructure;

import com.yourname.donation.expense.domain.Expense;
import com.yourname.donation.expense.domain.ExpenseStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ExpenseRepository extends JpaRepository<Expense, Long> {

    Optional<Expense> findByPublicId(UUID publicId);

    /** Lấy campaign_id bằng truy vấn đơn giá trị (không nạp entity) để khóa chiến dịch trước khi nạp khoản chi. */
    @Query("select e.campaignId from Expense e where e.publicId = :publicId")
    Optional<Long> findCampaignIdByPublicId(@Param("publicId") UUID publicId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Expense e where e.publicId = :publicId")
    Optional<Expense> findByPublicIdForUpdate(@Param("publicId") UUID publicId);

    Page<Expense> findByCampaignId(Long campaignId, Pageable pageable);

    Page<Expense> findByCampaignIdAndStatus(Long campaignId, ExpenseStatus status, Pageable pageable);

    Page<Expense> findByStatus(ExpenseStatus status, Pageable pageable);

    boolean existsByCampaignIdAndStatus(Long campaignId, ExpenseStatus status);

    interface CategoryTotal {
        String getCategory();

        Long getTotal();
    }

    @Query(nativeQuery = true, value = """
            SELECT category AS category, sum(amount) AS total FROM expenses
            WHERE campaign_id = :campaignId AND status = 'APPROVED' GROUP BY category ORDER BY total DESC""")
    List<CategoryTotal> approvedTotalsByCategory(@Param("campaignId") long campaignId);
}
