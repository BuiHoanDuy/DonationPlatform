package com.yourname.donation.interaction.infrastructure;

import com.yourname.donation.interaction.domain.Report;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReportRepository extends JpaRepository<Report, Long> {

    long countByTargetTypeAndTargetId(String targetType, Long targetId);

    Page<Report> findByStatus(String status, Pageable pageable);
}
