package com.receipt.reconciler.agent.config;


import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "spring.ai")
public record AiProviderProperties(
        Ollama ollama,
        Google google
) {

    private static final String DEFAULT_OLLAMA_MODEL = "qwen2.5:3b";
    private static final String DEFAULT_GOOGLE_MODEL = "gemini-3.6-flash";
    private static final String PLACEHOLDER_KEY = "dummy-local-key";

    public AiProviderProperties {
        ollama = ollama != null ? ollama : new Ollama(null);
        google = google != null ? google : new Google(null);
    }

    public String ollamaModel() {
        return ollama.chat().options().model();
    }

    public String googleModel() {
        return google.genai().chat().options().model();
    }

    public boolean hasValidGoogleApiKey() {
        String key = google.genai().apiKey();
        return key != null
                && !key.isBlank()
                && !PLACEHOLDER_KEY.equals(key)
                && !key.startsWith("${");
    }

    public record Ollama(Chat chat) {
        public Ollama {
            chat = chat != null ? chat : new Chat(null);
        }

        public record Chat(Options options) {
            public Chat {
                options = options != null ? options : new Options(DEFAULT_OLLAMA_MODEL);
            }

            public record Options(String model) {
                public Options {
                    model = (model == null || model.isBlank()) ? DEFAULT_OLLAMA_MODEL : model.trim();
                }
            }
        }
    }

    public record Google(Genai genai) {
        public Google {
            genai = genai != null ? genai : new Genai(PLACEHOLDER_KEY, null);
        }

        public record Genai(String apiKey, Chat chat) {
            public Genai {
                chat = chat != null ? chat : new Chat(null);
            }

            @Override
            public String toString() {
                return "Genai[apiKey=[PROTECTED], chat=" + chat + "]";
            }

            public record Chat(Options options) {
                public Chat {
                    options = options != null ? options : new Options(DEFAULT_GOOGLE_MODEL);
                }

                public record Options(String model) {
                    public Options {
                        model = (model == null || model.isBlank()) ? DEFAULT_GOOGLE_MODEL : model.trim();
                    }
                }
            }
        }
    }
}
