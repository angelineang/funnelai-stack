package com.clinicbot.controller;

import com.clinicbot.service.AccessRequestService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Public landing-page access request. No workspace session. */
@RestController
public class AccessRequestController {

    private static final int LIMIT = 5;
    private static final long WINDOW_MS = 10L * 60L * 1000L;

    private final AccessRequestService accessRequestService;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<String, Window>();

    public AccessRequestController(AccessRequestService accessRequestService) {
        this.accessRequestService = accessRequestService;
    }

    @PostMapping("/api/access-request")
    public Map<String, Object> request(@RequestBody(required = false) Map<String, String> body,
                                       HttpServletRequest request) {
        if (!allow(client(request))) {
            throw new IllegalStateException("Too many requests. Wait a few minutes, then try again.");
        }
        String email = body == null ? null : body.get("email");
        String plan = body == null ? null : body.get("plan");
        accessRequestService.request(email, plan);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("ok", Boolean.TRUE);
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
