package com.somil.jobportal.ai;

/** Chat features call models through OpenRouter's OpenAI-compatible API; the model is chosen per request. */
public final class OpenRouter {
    public static final String BASE_URL = "https://openrouter.ai/api";
    public static final String DEFAULT_MODEL = "openai/gpt-4.1-mini";

    private OpenRouter() { }
}
