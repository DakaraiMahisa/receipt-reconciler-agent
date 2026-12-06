package com.receipt.reconciler.agent.tools;

import com.receipt.reconciler.domain.entity.AgentRun;
import com.receipt.reconciler.domain.entity.Category;
import com.receipt.reconciler.domain.entity.Document;
import com.receipt.reconciler.domain.entity.StagedExpense;
import com.receipt.reconciler.domain.enums.DocumentStatus;
import com.receipt.reconciler.domain.enums.StagedExpenseStatus;
import com.receipt.reconciler.domain.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RequiredArgsConstructor
public class ReceiptReconcilerTools {

    private final AgentExecutionContext context;
    private final CategoryRepository categoryRepository;
    private final ExpenseRepository expenseRepository;
    private final StagedExpenseRepository stagedExpenseRepository;
    private final DocumentRepository documentRepository;
    private final AgentRunRepository agentRunRepository;

    public record CategoryDto(Long id, String name, String description) {
    }

    public record PastExpenseDto(
            String vendorNormalized,
            LocalDate expenseDate,
            BigDecimal totalAmount,
            String currency,
            String categoryName) {
    }

    @Tool(description = "List all valid expense categories with their numeric IDs and descriptions. Call this before staging an expense.")
    public Object listValidCategories() {
        int step = context.tryAcquireStep();
        if (step < 0) {
            return "STOP: Step budget exceeded. Do not call any further tools.";
        }

        List<CategoryDto> categories = categoryRepository.findAll().stream()
                .map(c -> new CategoryDto(c.getId(), c.getName(), c.getDescription()))
                .toList();

        context.recordTrace(step, "listValidCategories", Map.of(), "Returned " + categories.size() + " categories");
        return categories;
    }

    @Tool(description = "Search up to 10 past approved expenses by vendor keyword to normalize vendor naming and check for duplicate bills.")
    public Object searchPastExpenses(
            @ToolParam(description = "Vendor keyword to search, e.g. 'Amazon' or 'AWS'") String vendorKeyword) {
        int step = context.tryAcquireStep();
        if (step < 0) {
            return "STOP: Step budget exceeded. Do not call any further tools.";
        }

        String keyword = vendorKeyword == null ? "" : vendorKeyword.trim();
        List<PastExpenseDto> matches = expenseRepository
                .findByVendorNormalizedContainingIgnoreCaseOrderByExpenseDateDesc(keyword, PageRequest.of(0, 10))
                .stream()
                .map(e -> new PastExpenseDto(
                        e.getVendorNormalized(),
                        e.getExpenseDate(),
                        e.getTotalAmount(),
                        e.getCurrency(),
                        e.getCategory().getName()))
                .toList();

        context.recordTrace(
                step,
                "searchPastExpenses",
                Map.of("vendorKeyword", keyword),
                "Found " + matches.size() + " historical matches"
        );
        return matches;
    }

    @Tool(description = "Terminal tool: stage a validated expense entry in PENDING status for human approval.")
    public String stageExpenseEntry(
            @ToolParam(description = "Exact merchant name printed on receipt") String vendorRaw,
            @ToolParam(description = "Clean canonical vendor name, e.g. 'Amazon Web Services'") String vendorNormalized,
            @ToolParam(description = "Invoice date in ISO format YYYY-MM-DD") String expenseDateIso,
            @ToolParam(description = "Total amount including tax as decimal string, e.g. '42.50'") String totalAmount,
            @ToolParam(description = "Tax amount as decimal string, or '0.00' if none") String taxAmount,
            @ToolParam(description = "3-letter ISO currency code, e.g. 'USD' or 'INR'") String currency,
            @ToolParam(description = "Valid numeric categoryId returned by listValidCategories") Long categoryId,
            @ToolParam(description = "Confidence score between 0.00 and 1.00") String confidenceScore,
            @ToolParam(description = "Brief explanation of vendor normalization, category choice, and duplicate check") String reasoningNote) {

        int step = context.tryAcquireStep();
        if (step < 0) {
            return "STOP: Step budget exceeded. Do not call any further tools.";
        }
        if (context.isTerminalActionCompleted()) {
            return "Terminal action already completed for this document. Finish immediately.";
        }

        Map<String, Object> args = new LinkedHashMap<>();
        args.put("vendorNormalized", vendorNormalized);
        args.put("expenseDateIso", expenseDateIso);
        args.put("totalAmount", totalAmount);
        args.put("taxAmount", taxAmount);
        args.put("currency", currency);
        args.put("categoryId", categoryId);

        try {
            if (vendorNormalized == null || vendorNormalized.isBlank()) {
                return recordValidationFailure(step, args, "vendorNormalized must not be blank.");
            }
            LocalDate parsedDate = LocalDate.parse(expenseDateIso.trim());
            BigDecimal total = new BigDecimal(totalAmount.trim()).setScale(2, RoundingMode.HALF_UP);
            BigDecimal tax = (taxAmount == null || taxAmount.isBlank())
                    ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                    : new BigDecimal(taxAmount.trim()).setScale(2, RoundingMode.HALF_UP);

            if (total.compareTo(BigDecimal.ZERO) <= 0) {
                return recordValidationFailure(step, args, "totalAmount must be greater than 0.00.");
            }
            if (tax.compareTo(BigDecimal.ZERO) < 0 || tax.compareTo(total) > 0) {
                return recordValidationFailure(step, args, "taxAmount must be between 0.00 and totalAmount.");
            }

            String cleanCurrency = (currency == null || currency.trim().length() != 3)
                    ? "USD"
                    : currency.trim().toUpperCase();

            Category category = categoryRepository.findById(categoryId).orElse(null);
            if (category == null) {
                return recordValidationFailure(step, args, "Invalid categoryId " + categoryId + ". Call listValidCategories first.");
            }

            BigDecimal confidence = parseConfidence(confidenceScore);

            Document document = documentRepository.findById(context.getDocumentId())
                    .orElseThrow(() -> new IllegalStateException("Document not found"));
            AgentRun agentRun = agentRunRepository.findById(context.getAgentRunId())
                    .orElseThrow(() -> new IllegalStateException("AgentRun not found"));

            StagedExpense staged = new StagedExpense();
            staged.setDocument(document);
            staged.setAgentRun(agentRun);
            staged.setVendorRaw(vendorRaw);
            staged.setVendorNormalized(vendorNormalized.trim());
            staged.setExpenseDate(parsedDate);
            staged.setTotalAmount(total);
            staged.setTaxAmount(tax);
            staged.setCurrency(cleanCurrency);
            staged.setCategory(category);
            staged.setConfidenceScore(confidence);
            staged.setReasoningNote(reasoningNote != null && !reasoningNote.isBlank()
                    ? reasoningNote.trim()
                    : "Extracted and staged by reconciler agent.");
            staged.setStatus(StagedExpenseStatus.PENDING);
            stagedExpenseRepository.save(staged);

            document.setStatus(DocumentStatus.STAGED);
            documentRepository.save(document);

            context.markTerminalActionCompleted();
            context.recordTrace(step, "stageExpenseEntry", args, "SUCCESS: Staged expense " + staged.getId());
            return "SUCCESS: Staged expense ID " + staged.getId() + ". Task complete—do not call any more tools.";
        } catch (DateTimeParseException ex) {
            return recordValidationFailure(step, args, "expenseDateIso must be YYYY-MM-DD.");
        } catch (NumberFormatException ex) {
            return recordValidationFailure(step, args, "totalAmount, taxAmount, and confidenceScore must be valid numbers.");
        }
    }

    @Tool(description = "Terminal tool: flag the receipt for manual human review when text is unreadable, amounts conflict, or key fields are missing.")
    public String flagForManualReview(
            @ToolParam(description = "Clear explanation of why automated staging could not be completed") String reason) {

        int step = context.tryAcquireStep();
        if (step < 0) {
            return "STOP: Step budget exceeded. Do not call any further tools.";
        }
        if (context.isTerminalActionCompleted()) {
            return "Terminal action already completed for this document. Finish immediately.";
        }

        String cleanReason = (reason == null || reason.isBlank())
                ? "Flagged by agent due to ambiguous receipt details."
                : reason.trim();

        Document document = documentRepository.findById(context.getDocumentId())
                .orElseThrow(() -> new IllegalStateException("Document not found"));
        document.setStatus(DocumentStatus.NEEDS_REVIEW);
        documentRepository.save(document);

        context.markTerminalActionCompleted();
        context.recordTrace(step, "flagForManualReview", Map.of("reason", cleanReason), "SUCCESS: Marked NEEDS_REVIEW");
        return "SUCCESS: Document flagged for manual review. Task complete—do not call any more tools.";
    }

    private String recordValidationFailure(int step, Map<String, Object> args, String errorMessage) {
        context.recordTrace(step, "stageExpenseEntry", args, "VALIDATION_ERROR: " + errorMessage);
        return "VALIDATION_ERROR: " + errorMessage + " Correct the parameters and try again.";
    }

    private BigDecimal parseConfidence(String raw) {
        if (raw == null || raw.isBlank()) {
            return new BigDecimal("0.80");
        }
        BigDecimal value = new BigDecimal(raw.trim()).setScale(2, RoundingMode.HALF_UP);
        if (value.compareTo(BigDecimal.ZERO) < 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (value.compareTo(BigDecimal.ONE) > 0) {
            return BigDecimal.ONE.setScale(2, RoundingMode.HALF_UP);
        }
        return value;
    }
}