package com.receipt.reconciler.approval.service;

import com.receipt.reconciler.domain.entity.Category;
import com.receipt.reconciler.domain.entity.Document;
import com.receipt.reconciler.domain.entity.Expense;
import com.receipt.reconciler.domain.entity.StagedExpense;
import com.receipt.reconciler.domain.enums.DocumentStatus;
import com.receipt.reconciler.domain.enums.StagedExpenseStatus;
import com.receipt.reconciler.domain.repository.CategoryRepository;
import com.receipt.reconciler.domain.repository.ExpenseRepository;
import com.receipt.reconciler.domain.repository.StagedExpenseRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ApprovalService {

    private final StagedExpenseRepository stagedExpenseRepository;
    private final ExpenseRepository expenseRepository;
    private final CategoryRepository categoryRepository;

    public record ApprovalOverrides(
            String vendorNormalized,
            LocalDate expenseDate,
            BigDecimal totalAmount,
            BigDecimal taxAmount,
            String currency,
            Long categoryId) {
    }

    @Transactional
    public Expense approve(UUID stagedExpenseId, ApprovalOverrides overrides) {
        Objects.requireNonNull(stagedExpenseId, "stagedExpenseId must not be null");

        StagedExpense staged = stagedExpenseRepository.findByIdForUpdate(stagedExpenseId)
                .orElseThrow(() -> new IllegalArgumentException("Staged expense not found: " + stagedExpenseId));

        if (staged.getStatus() != StagedExpenseStatus.PENDING) {
            throw new IllegalStateException("Staged expense cannot be approved in status: " + staged.getStatus());
        }

        if (overrides != null) {
            applyOverrides(staged, overrides);
        }

        validateBeforeCommit(staged);

        staged.setStatus(StagedExpenseStatus.APPROVED);
        Document document = staged.getDocument();
        document.setStatus(DocumentStatus.APPROVED);

        Expense expense = new Expense();
        expense.setStagedExpense(staged);
        expense.setVendorNormalized(staged.getVendorNormalized());
        expense.setExpenseDate(staged.getExpenseDate());
        expense.setTotalAmount(staged.getTotalAmount());
        expense.setTaxAmount(staged.getTaxAmount());
        expense.setCurrency(staged.getCurrency());
        expense.setCategory(staged.getCategory());

        Expense savedExpense = expenseRepository.save(expense);
        log.info("Approved stagedExpenseId={} -> expenseId={} vendor={} total={} {}",
                stagedExpenseId, savedExpense.getId(), savedExpense.getVendorNormalized(),
                savedExpense.getTotalAmount(), savedExpense.getCurrency());
        return savedExpense;
    }

    @Transactional
    public StagedExpense reject(UUID stagedExpenseId, String rejectionReason, boolean requeueDocument) {
        Objects.requireNonNull(stagedExpenseId, "stagedExpenseId must not be null");

        StagedExpense staged = stagedExpenseRepository.findByIdForUpdate(stagedExpenseId)
                .orElseThrow(() -> new IllegalArgumentException("Staged expense not found: " + stagedExpenseId));

        if (staged.getStatus() != StagedExpenseStatus.PENDING) {
            throw new IllegalStateException("Staged expense cannot be rejected in status: " + staged.getStatus());
        }

        staged.setStatus(StagedExpenseStatus.REJECTED);
        if (rejectionReason != null && !rejectionReason.isBlank()) {
            staged.setReasoningNote(staged.getReasoningNote() + " | Rejected by reviewer: " + rejectionReason.trim());
        }

        Document document = staged.getDocument();
        document.setStatus(requeueDocument ? DocumentStatus.NEEDS_REVIEW : DocumentStatus.APPROVED);

        log.info("Rejected stagedExpenseId={} requeueDocument={}", stagedExpenseId, requeueDocument);
        return staged;
    }

    private void applyOverrides(StagedExpense staged, ApprovalOverrides overrides) {
        if (overrides.vendorNormalized() != null && !overrides.vendorNormalized().isBlank()) {
            staged.setVendorNormalized(overrides.vendorNormalized().trim());
        }
        if (overrides.expenseDate() != null) {
            staged.setExpenseDate(overrides.expenseDate());
        }
        if (overrides.totalAmount() != null) {
            staged.setTotalAmount(overrides.totalAmount().setScale(2, RoundingMode.HALF_UP));
        }
        if (overrides.taxAmount() != null) {
            staged.setTaxAmount(overrides.taxAmount().setScale(2, RoundingMode.HALF_UP));
        }
        if (overrides.currency() != null && overrides.currency().trim().length() == 3) {
            staged.setCurrency(overrides.currency().trim().toUpperCase());
        }
        if (overrides.categoryId() != null) {
            Category category = categoryRepository.findById(overrides.categoryId())
                    .orElseThrow(() -> new IllegalArgumentException("Invalid categoryId: " + overrides.categoryId()));
            staged.setCategory(category);
        }
    }

    private void validateBeforeCommit(StagedExpense staged) {
        if (staged.getVendorNormalized() == null || staged.getVendorNormalized().isBlank()) {
            throw new IllegalArgumentException("Vendor name is required before approving.");
        }
        if (staged.getExpenseDate() == null) {
            throw new IllegalArgumentException("Expense date is required before approving.");
        }
        if (staged.getTotalAmount() == null || staged.getTotalAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Total amount must be greater than zero.");
        }
        BigDecimal tax = staged.getTaxAmount() != null ? staged.getTaxAmount() : BigDecimal.ZERO;
        if (tax.compareTo(BigDecimal.ZERO) < 0 || tax.compareTo(staged.getTotalAmount()) > 0) {
            throw new IllegalArgumentException("Tax amount must be between 0.00 and total amount.");
        }
        if (staged.getCategory() == null) {
            throw new IllegalArgumentException("A valid expense category must be selected before approving.");
        }
    }
}