package com.receipt.reconciler.agent.service;

import com.receipt.reconciler.agent.config.AgentRoutingProperties;
import com.receipt.reconciler.agent.config.AiProviderProperties;
import com.receipt.reconciler.domain.enums.ModelProvider;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class ModelRouterService {

    @Qualifier("ollamaChatClient")
    private final ChatClient ollamaChatClient;

    @Qualifier("googleGenAiChatClient")
    private final ChatClient googleGenAiChatClient;

    private final AiProviderProperties aiProviderProperties;
    private final AgentRoutingProperties routingProperties;

    public record SelectedModel(ModelProvider provider, String modelName, ChatClient client) {
    }

    public SelectedModel selectModel(String sanitizedText, ModelProvider requestedProvider) {
        Objects.requireNonNull(sanitizedText, "sanitizedText must not be null");

        int textLength = sanitizedText.length();
        boolean googleAvailable = aiProviderProperties.hasValidGoogleApiKey();

        if (requestedProvider == ModelProvider.OLLAMA) {
            log.debug("Routing to OLLAMA (explicitly requested, textLength={})", textLength);
            return buildOllamaSelection();
        }

        if (requestedProvider == ModelProvider.GOOGLE_GENAI) {
            if (googleAvailable) {
                log.debug("Routing to GOOGLE_GENAI (explicitly requested, textLength={})", textLength);
                return buildGoogleSelection();
            }
            log.warn("GOOGLE_GENAI was explicitly requested, but no valid API key is configured; falling back to OLLAMA");
            return buildOllamaSelection();
        }

        int threshold = routingProperties.cloudEscalationCharThreshold();
        if (googleAvailable && textLength > threshold) {
            log.debug("Escalating to GOOGLE_GENAI (textLength={} exceeds threshold={})", textLength, threshold);
            return buildGoogleSelection();
        }

        log.debug("Routing to OLLAMA (default local policy, textLength={}, threshold={})", textLength, threshold);
        return buildOllamaSelection();
    }

    private SelectedModel buildOllamaSelection() {
        return new SelectedModel(
                ModelProvider.OLLAMA,
                aiProviderProperties.ollamaModel(),
                ollamaChatClient
        );
    }

    private SelectedModel buildGoogleSelection() {
        return new SelectedModel(
                ModelProvider.GOOGLE_GENAI,
                aiProviderProperties.googleModel(),
                googleGenAiChatClient
        );
    }
}