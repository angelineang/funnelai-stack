package com.clinicbot.controller;

import com.clinicbot.config.ChannelProperties;
import com.clinicbot.domain.MetaDataDeletionRequest;
import com.clinicbot.service.MetaDataDeletionService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Meta data-deletion callback + public status check.
 *
 * Callback URL for Meta App settings:
 *   POST https://antcore.ai/api/meta/data-deletion/callback
 * Meta sends form field signed_request; we answer JSON
 * {url, confirmation_code} as Meta requires. The status URL shows only
 * the confirmation code and status — never the Meta user id or any
 * personal data. The human instructions page at /data-deletion stays.
 */
@RestController
public class MetaDataDeletionController {

    private final MetaDataDeletionService service;
    private final ChannelProperties properties;

    public MetaDataDeletionController(MetaDataDeletionService service,
                                      ChannelProperties properties) {
        this.service = service;
        this.properties = properties;
    }

    @PostMapping(value = "/api/meta/data-deletion/callback",
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> callback(
            @RequestParam(name = "signed_request", required = false) String signedRequest) {
        try {
            MetaDataDeletionRequest request = service.handleCallback(signedRequest);
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("url", baseUrl() + "/data-deletion-status/" + request.getConfirmationCode());
            body.put("confirmation_code", request.getConfirmationCode());
            return ResponseEntity.ok(body);
        } catch (MetaDataDeletionService.InvalidSignedRequestException e) {
            return error(HttpStatus.BAD_REQUEST, e.getMessage());
        } catch (MetaDataDeletionService.NotConfiguredException e) {
            return error(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
        }
    }

    @GetMapping(value = "/api/meta/data-deletion/status/{code}",
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> statusJson(@PathVariable String code) {
        Optional<MetaDataDeletionRequest> found = service.findByConfirmationCode(code);
        if (!found.isPresent()) {
            return error(HttpStatus.NOT_FOUND, "Unknown confirmation code.");
        }
        MetaDataDeletionRequest request = found.get();
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("confirmation_code", request.getConfirmationCode());
        body.put("status", request.getStatus());
        body.put("requested_at", String.valueOf(request.getCreatedAt()));
        body.put("completed_at",
                request.getCompletedAt() == null ? null : String.valueOf(request.getCompletedAt()));
        return ResponseEntity.ok(body);
    }

    @GetMapping(value = "/data-deletion-status/{code}",
            produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> statusPage(@PathVariable String code) {
        Optional<MetaDataDeletionRequest> found = service.findByConfirmationCode(code);
        String title;
        String message;
        HttpStatus httpStatus = HttpStatus.OK;
        if (!found.isPresent()) {
            httpStatus = HttpStatus.NOT_FOUND;
            title = "Unknown confirmation code";
            message = "We could not find a data deletion request with this confirmation code.";
        } else {
            MetaDataDeletionRequest request = found.get();
            if (MetaDataDeletionRequest.STATUS_COMPLETED.equals(request.getStatus())) {
                title = "Deletion completed";
                message = "Your data deletion request has been completed.";
            } else {
                title = "Deletion in progress";
                message = "Your data deletion request has been received and is being processed. "
                        + "We complete verified deletion within 30 days.";
            }
        }
        String safeCode = escapeHtml(code);
        String html = "<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
                + "<title>AntcoreAI data deletion status</title></head>"
                + "<body style=\"font-family:system-ui,sans-serif;max-width:640px;margin:48px auto;padding:0 20px;color:#0b1220\">"
                + "<h1>" + title + "</h1><p>" + message + "</p>"
                + "<p>Confirmation code: <code>" + safeCode + "</code></p>"
                + "<p>Questions: <a href=\"mailto:admin@antcore.ai\">admin@antcore.ai</a> · "
                + "<a href=\"/data-deletion\">Data deletion instructions</a></p>"
                + "</body></html>";
        return ResponseEntity.status(httpStatus).body(html);
    }

    private String baseUrl() {
        String base = properties.getPublicBaseUrl();
        if (base == null || base.trim().isEmpty()) {
            return "https://antcore.ai";
        }
        String trimmed = base.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String message) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("error", message);
        return ResponseEntity.status(status).body(body);
    }

    private static String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
