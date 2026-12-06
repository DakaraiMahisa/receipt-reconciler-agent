package com.receipt.reconciler.agent.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.agent")
public record AgentExecutionProperties(
        @Min(1) @Max(25) int maxSteps
) {
    public AgentExecutionProperties {
        if (maxSteps <= 0) {
            maxSteps = 6;
        }
    }
}