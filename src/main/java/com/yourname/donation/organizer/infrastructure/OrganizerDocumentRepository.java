package com.yourname.donation.organizer.infrastructure;

import com.yourname.donation.organizer.domain.OrganizerDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface OrganizerDocumentRepository extends JpaRepository<OrganizerDocument, Long> {

    List<OrganizerDocument> findByOrganizerId(Long organizerId);

    @Modifying(flushAutomatically = true)
    @Query("delete from OrganizerDocument d where d.organizerId = :organizerId")
    void deleteByOrganizerId(@Param("organizerId") Long organizerId);
}
