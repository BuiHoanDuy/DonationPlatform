package com.yourname.donation.expense.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "expense_attachments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExpenseAttachment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "expense_id", nullable = false)
    private Long expenseId;

    @Column(name = "file_id", nullable = false)
    private Long fileId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static ExpenseAttachment of(Long expenseId, Long fileId, Instant now) {
        ExpenseAttachment attachment = new ExpenseAttachment();
        attachment.expenseId = expenseId;
        attachment.fileId = fileId;
        attachment.createdAt = now;
        return attachment;
    }
}
