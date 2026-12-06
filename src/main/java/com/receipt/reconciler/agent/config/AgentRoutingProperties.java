package com.receipt.reconciler.agent.config;



import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.agent.routing")
public record AgentRoutingProperties(
        @Positive int cloudEscalationCharThreshold
) {
    public AgentRoutingProperties {
        if (cloudEscalationCharThreshold <= 0) {
            cloudEscalationCharThreshold = 1500;
        }
    }
}
