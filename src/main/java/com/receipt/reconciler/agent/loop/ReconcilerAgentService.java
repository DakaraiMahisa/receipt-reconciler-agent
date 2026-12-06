package com.receipt.reconciler.agent.loop;


import com.receipt.reconciler.agent.config.AgentExecutionProperties;
import com.receipt.reconciler.agent.service.ModelRouterService;
import com.receipt.reconciler.agent.tools.AgentExecutionContext;
import com.receipt.reconciler.agent.tools.ReceiptReconcilerTools;
import com.receipt.reconciler.domain.entity.AgentRun;
import com.receipt.reconciler.domain.entity.Document;
import com.receipt.reconciler.domain.enums.AgentRunStatus;
import com.receipt.reconciler.domain.enums.DocumentStatus;
import com.receipt.reconciler.domain.enums.ModelProvider;
import com.receipt.reconciler.domain.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;


import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReconcilerAgentService {

    private static final List<DocumentStatus> CLAIMABLE_STATUSES =
            List.of(DocumentStatus.NEW, DocumentStatus.NEEDS_REVIEW);

    private static final int MAX_ERROR_MESSAGE_LENGTH = 2000;

    private static final String SYSTEM_PROMPT = """
            You are a precise financial receipt reconciliation agent.
            Your goal is to inspect sanitized receipt text, check valid expense categories and historical vendor records,
            and either stage a clean expense entry or flag ambiguous documents for human review.

            Strict operating rules:
            1. Always call listValidCategories first to obtain valid numeric category IDs.
            2. Call searchPastExpenses with the likely vendor name to normalize vendor naming and spot potential duplicates.
            3. If the receipt has a clear vendor, date, and positive total amount, call stageExpenseEntry exactly once.
            4. If key fields are missing, contradictory, or unreadable, call flagForManualReview exactly once.
            5. Never invent category IDs or fabricate missing totals.
            """;

    private final DocumentRepository documentRepository;
    private final AgentRunRepository agentRunRepository;
    private final CategoryRepository categoryRepository;
    private final ExpenseRepository expenseRepository;
    private final StagedExpenseRepository stagedExpenseRepository;
    private final ModelRouterService modelRouterService;
    private final AgentExecutionProperties executionProperties;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;

    private record RunSetup(
            UUID documentId,
            String fileName,
            String sanitizedText,
            ModelRouterService.SelectedModel selectedModel,
            UUID runId) {
    }

    public AgentRun reconcileDocument(UUID documentId, ModelProvider preferredProvider) {
        Objects.requireNonNull(documentId, "documentId must not be null");

        RunSetup setup = initializeRun(documentId, preferredProvider);
        int maxSteps = executionProperties.maxSteps();

        log.info("Starting reconciliation runId={} for documentId={} using provider={} model={} maxSteps={}",
                setup.runId(), setup.documentId(), setup.selectedModel().provider(),
                setup.selectedModel().modelName(), maxSteps);

        AgentExecutionContext context = new AgentExecutionContext(setup.documentId(), setup.runId(), maxSteps);
        ReceiptReconcilerTools tools = new ReceiptReconcilerTools(
                context,
                categoryRepository,
                expenseRepository,
                stagedExpenseRepository,
                documentRepository,
                agentRunRepository
        );

        long startNanos = System.nanoTime();
        try {
            String userPrompt = "Reconcile this sanitized receipt (file: " + setup.fileName() + "):\n\n"
                    + setup.sanitizedText();

            ChatResponse response = setup.selectedModel().client()
                    .prompt()
                    .system(SYSTEM_PROMPT)
                    .user(userPrompt)
                    .tools(tools)
                    .call()
                    .chatResponse();

            long latencyMs = elapsedMillis(startNanos);
            return finalizeSuccessOrIncomplete(setup.runId(), setup.documentId(), context, response, latencyMs, maxSteps);
        } catch (Exception ex) {
            long latencyMs = elapsedMillis(startNanos);
            log.error("Agent execution failed for runId={}, documentId={}", setup.runId(), setup.documentId(), ex);
            return finalizeFailure(setup.runId(), setup.documentId(), context, latencyMs, ex.getMessage());
        }
    }

    private RunSetup initializeRun(UUID documentId, ModelProvider preferredProvider) {
        RunSetup setup = transactionTemplate.execute(status -> {
            Document existing = documentRepository.findById(documentId)
                    .orElseThrow(() -> new IllegalArgumentException("Document not found: " + documentId));

            int claimed = documentRepository.claimForProcessing(documentId, CLAIMABLE_STATUSES);
            if (claimed == 0) {
                throw new IllegalStateException("Document cannot be reconciled in status: " + existing.getStatus());
            }

            ModelRouterService.SelectedModel selected =
                    modelRouterService.selectModel(existing.getRawText(), preferredProvider);

            AgentRun run = new AgentRun();
            run.setDocument(existing);
            run.setModelProvider(selected.provider());
            run.setModelName(selected.modelName());
            run.setStatus(AgentRunStatus.RUNNING);
            AgentRun savedRun = agentRunRepository.save(run);

            return new RunSetup(
                    existing.getId(),
                    existing.getFileName(),
                    existing.getRawText(),
                    selected,
                    savedRun.getId()
            );
        });

        return Objects.requireNonNull(setup, "Failed to initialize agent run transaction");
    }

    private AgentRun finalizeSuccessOrIncomplete(
            UUID runId,
            UUID documentId,
            AgentExecutionContext context,
            ChatResponse response,
            long latencyMs,
            int maxSteps) {

        AgentRunStatus finalStatus;
        String errorMessage = null;

        if (context.isTerminalActionCompleted()) {
            finalStatus = AgentRunStatus.COMPLETED;
        } else if (context.isMaxStepsExceeded()) {
            finalStatus = AgentRunStatus.MAX_STEPS_EXCEEDED;
            errorMessage = "Agent exhausted max step budget (" + maxSteps + ") without calling a terminal tool.";
        } else {
            finalStatus = AgentRunStatus.FAILED;
            errorMessage = "Agent exited without calling stageExpenseEntry or flagForManualReview.";
        }

        final String resolvedError = errorMessage;
        return Objects.requireNonNull(transactionTemplate.execute(txStatus -> {
            AgentRun run = agentRunRepository.findById(runId)
                    .orElseThrow(() -> new IllegalStateException("AgentRun not found: " + runId));

            populateMetrics(run, context, latencyMs);
            extractTokenUsage(run, response);
            run.setStatus(finalStatus);
            run.setErrorMessage(truncateError(resolvedError));

            if (finalStatus != AgentRunStatus.COMPLETED) {
                markDocumentNeedsReview(documentId);
            }

            AgentRun saved = agentRunRepository.save(run);
            log.info("Finished reconciliation runId={} status={} steps={} latencyMs={}",
                    runId, finalStatus, saved.getStepCount(), latencyMs);
            return saved;
        }));
    }

    private AgentRun finalizeFailure(
            UUID runId,
            UUID documentId,
            AgentExecutionContext context,
            long latencyMs,
            String rawErrorMessage) {

        return Objects.requireNonNull(transactionTemplate.execute(txStatus -> {
            AgentRun run = agentRunRepository.findById(runId)
                    .orElseThrow(() -> new IllegalStateException("AgentRun not found: " + runId));

            populateMetrics(run, context, latencyMs);
            run.setStatus(AgentRunStatus.FAILED);
            run.setErrorMessage(truncateError(
                    rawErrorMessage != null && !rawErrorMessage.isBlank()
                            ? rawErrorMessage
                            : "Unexpected runtime failure during LLM invocation."
            ));

            markDocumentNeedsReview(documentId);
            return agentRunRepository.save(run);
        }));
    }

    private void populateMetrics(AgentRun run, AgentExecutionContext context, long latencyMs) {
        Objects.requireNonNull(run, "run must not be null");
        Objects.requireNonNull(context, "context must not be null");

        run.setLatencyMs(Math.max(0L, latencyMs));
        run.setStepCount(context.getExecutedSteps());
        run.setToolTrace(toToolTrace(context));
    }

    private List<Map<String, Object>> toToolTrace(AgentExecutionContext context) {
        try {
            return objectMapper.convertValue(
                    context.getTraceSnapshot(),
                    new TypeReference<List<Map<String, Object>>>() {}
            );
        } catch (JacksonException | IllegalArgumentException ex) {
            log.error(
                    "Failed to convert tool trace for documentId={}, runId={}",
                    context.getDocumentId(),
                    context.getAgentRunId(),
                    ex
            );

            return List.of(Map.of(
                    "step", 0,
                    "toolName", "SYSTEM",
                    "arguments", Map.of(),
                    "outcome", "TOOL_TRACE_SERIALIZATION_FAILED",
                    "timestamp", Instant.now().toString()
            ));
        }
    }

    private void extractTokenUsage(AgentRun run, ChatResponse response) {
        if (response != null && response.getMetadata() != null && response.getMetadata().getUsage() != null) {
            Usage usage = response.getMetadata().getUsage();
            run.setPromptTokens(usage.getPromptTokens());
            run.setCompletionTokens(usage.getCompletionTokens());
        }
    }

    private void markDocumentNeedsReview(UUID documentId) {
        documentRepository.findById(documentId).ifPresent(doc -> {
            if (doc.getStatus() == DocumentStatus.PROCESSING) {
                doc.setStatus(DocumentStatus.NEEDS_REVIEW);
                documentRepository.save(doc);
            }
        });
    }

    private static long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    private static String truncateError(String message) {
        if (message == null || message.length() <= MAX_ERROR_MESSAGE_LENGTH) {
            return message;
        }
        return message.substring(0, MAX_ERROR_MESSAGE_LENGTH);
    }
}