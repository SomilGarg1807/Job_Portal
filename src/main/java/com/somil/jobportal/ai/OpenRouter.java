package com.somil.jobportal.ai;

import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.openai.api.ResponseFormat;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.web.client.RestClient;

import com.somil.jobportal.services.AiAssistantService.AssistantException;

/** Chat features call models through OpenRouter's OpenAI-compatible API; the model is chosen per request. */
public final class OpenRouter {
    public static final String BASE_URL = "https://openrouter.ai/api";
    public static final String DEFAULT_MODEL = "openai/gpt-4.1-mini";
    private static final Logger log = LoggerFactory.getLogger(OpenRouter.class);
    private static final Pattern STATUS = Pattern.compile("(\\d{3}) ");

    private OpenRouter() { }

    /** One attempt only: a person is waiting, and the session limit already spaces out retries. */
    public static ChatClient jsonChat(String apiKey, String model, double temperature, int maxTokens) {
        var timeouts = new SimpleClientHttpRequestFactory();
        timeouts.setConnectTimeout(5_000);
        timeouts.setReadTimeout(30_000);
        return ChatClient.create(OpenAiChatModel.builder()
                .openAiApi(OpenAiApi.builder().baseUrl(BASE_URL).apiKey(apiKey)
                        .restClientBuilder(RestClient.builder().requestFactory(timeouts)).build())
                .defaultOptions(OpenAiChatOptions.builder().model(model).temperature(temperature).maxTokens(maxTokens)
                        .responseFormat(ResponseFormat.builder().type(ResponseFormat.Type.JSON_OBJECT).build()).build())
                .retryTemplate(RetryTemplate.builder().maxAttempts(1).build())
                .build());
    }

    /** A message fit for the browser. Provider payloads can echo the request, so they are never shown or logged. */
    public static AssistantException failure(String feature, RuntimeException ex) {
        int code = 0;
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            // Spring AI reports a provider error as "<status> <reason> - <body>"; keep the status only.
            Matcher status = STATUS.matcher(Objects.toString(cause.getMessage(), ""));
            if ((cause instanceof NonTransientAiException || cause instanceof TransientAiException) && status.lookingAt())
                code = Integer.parseInt(status.group(1));
        }
        log.warn("{} failed: {} (provider HTTP {})", feature, ex.getClass().getSimpleName(), code == 0 ? "none" : code);
        if (code == 429) return new AssistantException(429, "The AI provider's quota is temporarily exhausted. Please try again later.");
        if (code >= 500) return new AssistantException(503, "The AI provider is busy right now. Please try again in a minute.");
        return new AssistantException(502, "The AI provider is unavailable. Please try again later.");
    }
}
