package com.receipt.reconciler.agent.tools;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
public class AgentExecutionContext {

    public record ToolTraceEntry(
            int step,
            String toolName,
            Map<String, Object> arguments,
            String outcome,
            Instant timestamp) {

        public ToolTraceEntry {
            Objects.requireNonNull(toolName, "toolName must not be null");
            arguments = (arguments == null || arguments.isEmpty())
                    ? Map.of()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(arguments));
            outcome = outcome == null ? "" : outcome;
            timestamp = timestamp == null ? Instant.now() : timestamp;
        }
    }

    @Getter
    private final UUID documentId;

    @Getter
    private final UUID agentRunId;

    @Getter
    private final int maxSteps;

    private final AtomicInteger stepCounter = new AtomicInteger(0);
    private final AtomicBoolean terminalActionClaimed = new AtomicBoolean(false);
    private final AtomicBoolean maxStepsExceeded = new AtomicBoolean(false);
    private final List<ToolTraceEntry> trace = Collections.synchronizedList(new ArrayList<>());

    public AgentExecutionContext(UUID documentId, UUID agentRunId, int maxSteps) {
        this.documentId = Objects.requireNonNull(documentId, "documentId must not be null");
        this.agentRunId = Objects.requireNonNull(agentRunId, "agentRunId must not be null");
        if (maxSteps < 1) {
            throw new IllegalArgumentException("maxSteps must be at least 1, got: " + maxSteps);
        }
        this.maxSteps = maxSteps;
    }

    public int tryAcquireStep() {
        int current = stepCounter.updateAndGet(c -> c >= maxSteps ? maxSteps + 1 : c + 1);
        if (current > maxSteps) {
            maxStepsExceeded.set(true);
            log.warn("Step budget exceeded for documentId={}, runId={}, maxSteps={}",
                    documentId, agentRunId, maxSteps);
            return -1;
        }
        return current;
    }

    public boolean tryClaimTerminalAction() {
        return terminalActionClaimed.compareAndSet(false, true);
    }

    public void releaseTerminalAction() {
        terminalActionClaimed.set(false);
    }

    public boolean isTerminalActionCompleted() {
        return terminalActionClaimed.get();
    }

    public void markTerminalActionCompleted() {
        terminalActionClaimed.set(true);
    }

    public boolean isMaxStepsExceeded() {
        return maxStepsExceeded.get();
    }

    public int getExecutedSteps() {
        return Math.min(stepCounter.get(), maxSteps);
    }

    public void recordTrace(int step, String toolName, Map<String, Object> args, String outcome) {
        trace.add(new ToolTraceEntry(step, toolName, args, outcome, Instant.now()));
    }

    public List<ToolTraceEntry> getTraceSnapshot() {
        synchronized (trace) {
            return List.copyOf(trace);
        }
    }
}