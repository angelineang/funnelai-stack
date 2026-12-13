package com.clinicbot.config;

import com.clinicbot.service.TelemetryContext;
import com.clinicbot.service.TelemetryService;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingRequestWrapper;
import org.springframework.web.util.ContentCachingResponseWrapper;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * For each traced antcore API call, writes API_REQ then API_RES with a shared messageId.
 * Request/response bodies are cached and redacted before storage.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 20)
public class TelemetryFilter extends OncePerRequestFilter {

    private final TelemetryService telemetryService;

    public TelemetryFilter(TelemetryService telemetryService) {
        this.telemetryService = telemetryService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String hint = TelemetryService.classify(request.getMethod(), request.getRequestURI());
        if (hint == null) {
            chain.doFilter(request, response);
            return;
        }
        ContentCachingRequestWrapper req = request instanceof ContentCachingRequestWrapper
                ? (ContentCachingRequestWrapper) request
                : new ContentCachingRequestWrapper(request, 8192);
        ContentCachingResponseWrapper res = response instanceof ContentCachingResponseWrapper
                ? (ContentCachingResponseWrapper) response
                : new ContentCachingResponseWrapper(response);
        TelemetryContext.getOrCreateMessageId();
        TelemetryContext.setDeviceIp(TelemetryContext.resolveDeviceIp(
                request.getHeader("X-Forwarded-For"), request.getRemoteAddr()));
        String auth = request.getHeader("Authorization");
        String method = request.getMethod();
        String path = request.getRequestURI();
        try {
            chain.doFilter(req, res);
        } finally {
            try {
                String reqDetail = bodyOrQuery(req);
                telemetryService.recordAntcoreHop(TelemetryService.API_REQ, method, path, reqDetail, 0, auth);
                int status = res.getStatus();
                String resDetail = responseBody(res);
                telemetryService.recordAntcoreHop(TelemetryService.API_RES, method, path, resDetail, status, auth);
            } finally {
                TelemetryContext.clear();
                res.copyBodyToResponse();
            }
        }
    }

    private static String bodyOrQuery(ContentCachingRequestWrapper request) {
        byte[] buf = request.getContentAsByteArray();
        if (buf != null && buf.length > 0) {
            return new String(buf, charsetOf(request.getCharacterEncoding()));
        }
        String query = request.getQueryString();
        return query == null || query.isEmpty() ? null : query;
    }

    private static String responseBody(ContentCachingResponseWrapper response) {
        byte[] buf = response.getContentAsByteArray();
        if (buf == null || buf.length == 0) {
            return null;
        }
        return new String(buf, charsetOf(response.getCharacterEncoding()));
    }

    private static Charset charsetOf(String name) {
        if (name == null || name.trim().isEmpty()) {
            return StandardCharsets.UTF_8;
        }
        try {
            return Charset.forName(name);
        } catch (RuntimeException ex) {
            return StandardCharsets.UTF_8;
        }
    }
}
