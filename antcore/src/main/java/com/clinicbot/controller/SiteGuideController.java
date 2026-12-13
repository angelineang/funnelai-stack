package com.clinicbot.controller;

import com.clinicbot.service.SiteGuideService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Public guide for how to use the site. No workspace session. */
@RestController
public class SiteGuideController {

    private static final int LIMIT = 40;
    private static final long WINDOW_MS = 60L * 1000L;

    private final SiteGuideService siteGuideService;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<String, Window>();

    public SiteGuideController(SiteGuideService siteGuideService) {
        this.siteGuideService = siteGuideService;
    }

    @PostMapping("/api/site-guide")
    public Map<String, Object> ask(@RequestBody(required = false) Map<String, String> body,
                                   HttpServletRequest request) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        if (!allow(client(request))) {
            out.put("answer", "Too many questions. Wait a moment, then ask again.");
            return out;
        }
        String question = body == null ? "" : body.get("question");
        out.put("answer", siteGuideService.answer(question));
        return out;
    }

    private boolean allow(String key) {
        long now = System.currentTimeMillis();
        Window window = windows.get(key);
        if (window == null || now - window.start > WINDOW_MS) {
            windows.put(key, new Window(now, 1));
            return true;
        }
        if (window.count >= LIMIT) {
            return false;
        }
        window.count++;
        return true;
    }

    private static String client(HttpServletRequest request) {
        if (request == null) {
            return "local";
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.trim().isEmpty()) {
            int comma = forwarded.indexOf(',');
            return (comma < 0 ? forwarded : forwarded.substring(0, comma)).trim();
        }
        String remote = request.getRemoteAddr();
        return remote == null ? "local" : remote;
    }

    private static final class Window {
        private final long start;
        private int count;

        private Window(long start, int count) {
            this.start = start;
            this.count = count;
        }
    }
}
