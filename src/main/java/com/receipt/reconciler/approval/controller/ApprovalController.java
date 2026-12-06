package com.receipt.reconciler.approval.controller;


import com.receipt.reconciler.approval.service.ApprovalService;
import com.receipt.reconciler.domain.entity.Expense;
import com.receipt.reconciler.domain.entity.StagedExpense;
import com.receipt.reconciler.domain.enums.StagedExpenseStatus;
import com.receipt.reconciler.domain.repository.CategoryRepository;
import com.receipt.reconciler.domain.repository.ExpenseRepository;
import com.receipt.reconciler.domain.repository.StagedExpenseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ApprovalController {

    private final ApprovalService approvalService;
    private final StagedExpenseRepository stagedExpenseRepository;
    private final ExpenseRepository expenseRepository;
    private final CategoryRepository categoryRepository;

    public record CategoryItem(Long id, String name, String description) {
    }

    public record PendingApprovalItem(
            UUID stagedExpenseId,
            UUID documentId,
            String fileName,
            String sanitizedText,
            String modelProvider,
            String modelName,
            String vendorRaw,
            String vendorNormalized,
            LocalDate expenseDate,
            BigDecimal totalAmount,
            BigDecimal taxAmount,
            String currency,
            Long categoryId,
            String categoryName,
            BigDecimal confidenceScore,
            String reasoningNote,
            Instant createdAt) {
    }

    public record ApproveRequest(
            String vendorNormalized,
            LocalDate expenseDate,
            BigDecimal totalAmount,
            BigDecimal taxAmount,
            String currency,
            Long categoryId) {
    }

    public record RejectRequest(
            String reason,
            Boolean requeueDocument) {
    }

    public record ExpenseLedgerItem(
            UUID expenseId,
            String vendorNormalized,
            LocalDate expenseDate,
            BigDecimal totalAmount,
            BigDecimal taxAmount,
            String currency,
            String categoryName,
            Instant approvedAt) {
    }

    @GetMapping("/categories")
    public List<CategoryItem> listCategories() {
        return categoryRepository.findAll().stream()
                .map(c -> new CategoryItem(c.getId(), c.getName(), c.getDescription()))
                .toList();
    }

    @GetMapping("/approvals/pending")
    public List<PendingApprovalItem> listPendingApprovals() {
        return stagedExpenseRepository.findByStatusOrderByCreatedAtDesc(StagedExpenseStatus.PENDING).stream()
                .map(this::toPendingItem)
                .toList();
    }

    @PostMapping("/approvals/{stagedExpenseId}/approve")
    public ResponseEntity<ExpenseLedgerItem> approve(
            @PathVariable UUID stagedExpenseId,
            @RequestBody(required = false) ApproveRequest request) {

        ApprovalService.ApprovalOverrides overrides = request == null
                ? null
                : new ApprovalService.ApprovalOverrides(
                request.vendorNormalized(),
                request.expenseDate(),
                request.totalAmount(),
                request.taxAmount(),
                request.currency(),
                request.categoryId()
        );

        Expense approved = approvalService.approve(stagedExpenseId, overrides);
        return ResponseEntity.ok(toLedgerItem(approved));
    }

    @PostMapping("/approvals/{stagedExpenseId}/reject")
    public ResponseEntity<Void> reject(
            @PathVariable UUID stagedExpenseId,
            @RequestBody(required = false) RejectRequest request) {

        String reason = request != null ? request.reason() : null;
        boolean requeue = request == null || request.requeueDocument() == null || request.requeueDocument();
        approvalService.reject(stagedExpenseId, reason, requeue);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/expenses")
    public List<ExpenseLedgerItem> listApprovedExpenses() {
        return expenseRepository.findTop50ByOrderByApprovedAtDesc().stream()
                .map(this::toLedgerItem)
                .toList();
    }

    private PendingApprovalItem toPendingItem(StagedExpense se) {
        return new PendingApprovalItem(
                se.getId(),
                se.getDocument().getId(),
                se.getDocument().getFileName(),
                se.getDocument().getRawText(),
                se.getAgentRun().getModelProvider().name(),
                se.getAgentRun().getModelName(),
                se.getVendorRaw(),
                se.getVendorNormalized(),
                se.getExpenseDate(),
                se.getTotalAmount(),
                se.getTaxAmount(),
                se.getCurrency(),
                se.getCategory() != null ? se.getCategory().getId() : null,
                se.getCategory() != null ? se.getCategory().getName() : "Uncategorized",
                se.getConfidenceScore(),
                se.getReasoningNote(),
                se.getCreatedAt()
        );
    }

    private ExpenseLedgerItem toLedgerItem(Expense e) {
        return new ExpenseLedgerItem(
                e.getId(),
                e.getVendorNormalized(),
                e.getExpenseDate(),
                e.getTotalAmount(),
                e.getTaxAmount(),
                e.getCurrency(),
                e.getCategory().getName(),
                e.getApprovedAt()
        );
    }
}