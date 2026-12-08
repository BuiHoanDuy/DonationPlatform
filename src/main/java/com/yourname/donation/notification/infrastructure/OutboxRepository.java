package com.yourname.donation.notification.infrastructure;

import com.yourname.donation.notification.domain.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface OutboxRepository extends JpaRepository<OutboxEvent, Long> {

    /** SKIP LOCKED: nhiều instance cùng chạy job vẫn không lấy trùng tin của nhau. */
    @Query(nativeQuery = true, value = """
            SELECT * FROM outbox_events WHERE status = 'PENDING' AND next_retry_at <= :now
            ORDER BY id LIMIT :limit FOR UPDATE SKIP LOCKED""")
    List<OutboxEvent> lockDue(@Param("now") Instant now, @Param("limit") int limit);

    long countByStatus(String status);

    @Modifying
    @Query("delete from OutboxEvent e where e.status = 'SENT' and e.sentAt < :cutoff")
    int deleteSentBefore(@Param("cutoff") Instant cutoff);
}
