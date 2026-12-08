package com.yourname.donation.expense.infrastructure;

import com.yourname.donation.expense.domain.ExpenseAttachment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExpenseAttachmentRepository extends JpaRepository<ExpenseAttachment, Long> {

    List<ExpenseAttachment> findByExpenseId(Long expenseId);
}
