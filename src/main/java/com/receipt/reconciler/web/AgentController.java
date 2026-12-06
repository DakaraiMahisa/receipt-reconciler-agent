package com.receipt.reconciler.web;

import com.receipt.reconciler.agent.loop.ReconcilerAgentService;
import com.receipt.reconciler.domain.entity.AgentRun;
import com.receipt.reconciler.domain.enums.ModelProvider;
import com.receipt.reconciler.domain.repository.StagedExpenseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;


@RestController
@RequestMapping("/api/documents")
@RequiredArgsConstructor
public class AgentController {

    private final ReconcilerAgentService agentService;
    private final StagedExpenseRepository stagedExpenseRepository;

    public record ReconcileResponse(
            UUID runId,
            UUID documentId,
            String provider,
            String modelName,
            String runStatus,
            int stepCount,
            Long latencyMs,
            List<Map<String, Object>> toolTrace,
            StagedExpenseSummary stagedExpense) {
    }

    public record StagedExpenseSummary(
            UUID stagedExpenseId,
            String vendorNormalized,
            String expenseDate,
            String totalAmount,
            String taxAmount,
            String currency,
            String categoryName,
            String reasoningNote,
            String status) {
    }

    @PostMapping("/{documentId}/reconcile")
    public ResponseEntity<ReconcileResponse> reconcile(
            @PathVariable UUID documentId,
            @RequestParam(required = false) ModelProvider provider) {

        AgentRun run = agentService.reconcileDocument(documentId, provider);

        StagedExpenseSummary summary = stagedExpenseRepository
                .findByAgentRunId(run.getId())
                .map(se -> new StagedExpenseSummary(
                        se.getId(),
                        se.getVendorNormalized(),
                        se.getExpenseDate() != null ? se.getExpenseDate().toString() : null,
                        se.getTotalAmount().toPlainString(),
                        se.getTaxAmount().toPlainString(),
                        se.getCurrency(),
                        se.getCategory() != null ? se.getCategory().getName() : null,
                        se.getReasoningNote(),
                        se.getStatus().name()
                ))
                .orElse(null);

        return ResponseEntity.ok(new ReconcileResponse(
                run.getId(),
                documentId,
                run.getModelProvider().name(),
                run.getModelName(),
                run.getStatus().name(),
                run.getStepCount(),
                run.getLatencyMs(),
                run.getToolTrace(),
                summary
        ));
    }
}
