package com.yourname.donation.volunteer.infrastructure;

import com.yourname.donation.volunteer.domain.RegistrationStatus;
import com.yourname.donation.volunteer.domain.VolunteerRegistration;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface VolunteerRegistrationRepository extends JpaRepository<VolunteerRegistration, Long> {

    Page<VolunteerRegistration> findByUserId(Long userId, Pageable pageable);

    List<VolunteerRegistration> findByPositionIdOrderByCreatedAtAsc(Long positionId);

    /** BR-VL-2: người này có đơn còn hiệu lực ở hoạt động khác trùng khung giờ không (chạm đầu mút không tính là trùng). */
    @Query("""
            select count(r) > 0 from VolunteerRegistration r, VolunteerPosition p
            where p.id = r.positionId and r.userId = :userId and r.status in :statuses
              and p.startTime < :end and p.endTime > :start""")
    boolean hasOverlap(@Param("userId") long userId, @Param("statuses") Collection<RegistrationStatus> statuses,
                       @Param("start") Instant start, @Param("end") Instant end);

    @Query("""
            select r from VolunteerRegistration r, VolunteerPosition p
            where p.id = r.positionId and r.status = com.yourname.donation.volunteer.domain.RegistrationStatus.APPROVED
              and r.remindedAt is null and p.startTime > :now and p.startTime <= :until""")
    List<VolunteerRegistration> findDueForReminder(@Param("now") Instant now, @Param("until") Instant until);

    @Query("select coalesce(sum(r.volunteerHours), 0) from VolunteerRegistration r "
            + "where r.userId = :userId and r.status = com.yourname.donation.volunteer.domain.RegistrationStatus.ATTENDED")
    java.math.BigDecimal totalHours(@Param("userId") long userId);

    long countByUserIdAndStatus(Long userId, RegistrationStatus status);

    boolean existsByPositionIdAndUserIdAndStatusNotIn(Long positionId, Long userId, Collection<RegistrationStatus> statuses);
}
