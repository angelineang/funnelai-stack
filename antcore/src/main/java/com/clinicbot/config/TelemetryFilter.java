package com.clinicbot.config;

import com.clinicbot.service.TelemetryService;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingRequestWrapper;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * After a successful mutating settings/config or portal event call, writes one telemetry_log row.
 * Request bodies are cached so secrets can be redacted from the stored detail.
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
        String category = TelemetryService.classify(request.getMethod(), request.getRequestURI());
        if (category == null) {
            chain.doFilter(request, response);
            return;
        }
        ContentCachingRequestWrapper wrapped = request instanceof ContentCachingRequestWrapper
                ? (ContentCachingRequestWrapper) request
                : new ContentCachingRequestWrapper(request, 8192);
        try {
            chain.doFilter(wrapped, response);
        } finally {
            int status = response.getStatus();
            if (status >= 200 && status < 400) {
                String detail = bodyOrQuery(wrapped);
                telemetryService.record(category, request.getMethod(), request.getRequestURI(), detail,
                        status, request.getHeader("Authorization"));
            }
        }
    }

    private static String bodyOrQuery(ContentCachingRequestWrapper request) {
        byte[] buf = request.getContentAsByteArray();
        if (buf != null && buf.length > 0) {
            Charset charset = charsetOf(request.getCharacterEncoding());
            return new String(buf, charset);
        }
        String query = request.getQueryString();
        return query == null || query.isEmpty() ? null : query;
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
