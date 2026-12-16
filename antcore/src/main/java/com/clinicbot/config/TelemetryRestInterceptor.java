package com.clinicbot.config;

import com.clinicbot.service.TelemetryContext;
import com.clinicbot.service.TelemetryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpRequest;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.util.StreamUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Logs every RestTemplate call as HTTP_REQ + HTTP_RES under the current messageId.
 */
public class TelemetryRestInterceptor implements ClientHttpRequestInterceptor {

    private static final Logger log = LoggerFactory.getLogger(TelemetryRestInterceptor.class);

    private final TelemetryService telemetryService;

    public TelemetryRestInterceptor(TelemetryService telemetryService) {
        this.telemetryService = telemetryService;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        String url = request.getURI() == null ? "" : request.getURI().toString();
        String method = request.getMethod() == null ? "" : request.getMethod().name();
        String source = TelemetryService.sourceFromUrl(url);
        String reqBody = logBody(request.getHeaders().getContentType(), body);
        TelemetryContext.getOrCreateMessageId();
        record(TelemetryService.API_REQ, method, url, reqBody, 0, source);
        ClientHttpResponse response = null;
        byte[] responseBytes = new byte[0];
        int status = 0;
        try {
            response = execution.execute(request, body);
            status = response.getRawStatusCode();
            responseBytes = StreamUtils.copyToByteArray(response.getBody());
            String resBody = logBody(response.getHeaders().getContentType(), responseBytes);
            record(TelemetryService.API_RES, method, url, resBody, status, source);
            return new BufferingClientHttpResponse(response, responseBytes);
        } catch (IOException ex) {
            record(TelemetryService.API_RES, method, url,
                    "{\"error\":\"" + safe(ex.getMessage()) + "\"}", status > 0 ? status : 500, source);
            throw ex;
        } catch (RuntimeException ex) {
            record(TelemetryService.API_RES, method, url,
                    "{\"error\":\"" + safe(ex.getMessage()) + "\"}", status > 0 ? status : 500, source);
            throw ex;
        }
    }

    /** A failed log row must not replace the provider error or skip the HTTP call. */
    private void record(String phase, String method, String url, String body, int status, String source) {
        try {
            telemetryService.recordExternalHop(phase, method, url, body, status, source);
        } catch (RuntimeException ex) {
            log.warn("Telemetry hop was not stored: {}", ex.getMessage());
        }
    }

    /** Audio and file uploads are counted, not copied into the log. */
    public static String logBody(MediaType type, byte[] body) {
        if (body == null || body.length == 0) {
            return null;
        }
        if (type != null) {
            String mime = type.toString().toLowerCase(java.util.Locale.ROOT);
            if (mime.startsWith("multipart/") || mime.startsWith("audio/") || mime.startsWith("image/")
                    || mime.startsWith("video/") || mime.contains("octet-stream")) {
                return "bytes=" + body.length;
            }
        }
        int n = Math.min(body.length, 32);
        for (int i = 0; i < n; i++) {
            if (body[i] == 0) {
                return "bytes=" + body.length;
            }
        }
        return new String(body, StandardCharsets.UTF_8);
    }

    private static String safe(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "'");
    }

    private static final class BufferingClientHttpResponse implements ClientHttpResponse {
        private final ClientHttpResponse delegate;
        private final byte[] body;

        BufferingClientHttpResponse(ClientHttpResponse delegate, byte[] body) {
            this.delegate = delegate;
            this.body = body == null ? new byte[0] : body;
        }

        @Override
        public java.io.InputStream getBody() {
            return new ByteArrayInputStream(body);
        }

        @Override
        public org.springframework.http.HttpHeaders getHeaders() {
            return delegate.getHeaders();
        }

        @Override
        public org.springframework.http.HttpStatus getStatusCode() throws IOException {
            return delegate.getStatusCode();
        }

        @Override
        public int getRawStatusCode() throws IOException {
            return delegate.getRawStatusCode();
        }

        @Override
        public String getStatusText() throws IOException {
            return delegate.getStatusText();
        }

        @Override
        public void close() {
            delegate.close();
        }
    }
}
