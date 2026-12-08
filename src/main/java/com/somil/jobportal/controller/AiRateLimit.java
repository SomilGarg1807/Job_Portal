package com.somil.jobportal.controller;

import com.somil.jobportal.services.AiAssistantService.AssistantException;

import jakarta.servlet.http.HttpSession;

/** One AI request per 30 seconds per session, shared by every AI feature, without an unbounded per-user map. */
final class AiRateLimit {
    private AiRateLimit() { }

    static void check(HttpSession session) {
        synchronized (session) {
            long now = System.currentTimeMillis();
            Long last = (Long) session.getAttribute("aiLastRequest");
            if (last != null && now - last < 30_000) throw new AssistantException(429, "Please wait 30 seconds between AI requests.");
            session.setAttribute("aiLastRequest", now);
        }
    }
}
