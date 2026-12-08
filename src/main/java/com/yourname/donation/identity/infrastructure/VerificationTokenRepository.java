package com.yourname.donation.identity.infrastructure;

import com.yourname.donation.identity.domain.VerificationToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface VerificationTokenRepository extends JpaRepository<VerificationToken, Long> {

    /** Khóa dòng để một token chỉ dùng được một lần dù có nhiều request đồng thời. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from VerificationToken t where t.tokenHash = :hash")
    Optional<VerificationToken> findByTokenHashForUpdate(@Param("hash") String hash);

    @Modifying
    @Query("delete from VerificationToken t where t.expiresAt < :cutoff or t.usedAt < :cutoff")
    int deleteStale(@Param("cutoff") java.time.Instant cutoff);
}
