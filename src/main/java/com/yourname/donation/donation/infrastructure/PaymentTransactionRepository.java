package com.yourname.donation.donation.infrastructure;

import com.yourname.donation.donation.domain.PaymentTransaction;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, Long> {

    /** Khóa dòng: webhook gửi lặp hoặc đồng thời cho cùng một giao dịch được xử lý lần lượt, chỉ một lần có hiệu lực. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from PaymentTransaction t where t.transactionRef = :ref")
    Optional<PaymentTransaction> findByTransactionRefForUpdate(@Param("ref") String ref);

    Optional<PaymentTransaction> findByTransactionRef(String ref);

    List<PaymentTransaction> findByDonationId(Long donationId);
}
