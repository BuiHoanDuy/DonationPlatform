package com.yourname.donation.organizer.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "organizer_documents")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrganizerDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organizer_id", nullable = false)
    private Long organizerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "doc_type", nullable = false)
    private DocumentType docType;

    @Column(name = "file_id", nullable = false)
    private Long fileId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static OrganizerDocument of(Long organizerId, DocumentType docType, Long fileId, Instant now) {
        OrganizerDocument doc = new OrganizerDocument();
        doc.organizerId = organizerId;
        doc.docType = docType;
        doc.fileId = fileId;
        doc.createdAt = now;
        return doc;
    }
}
