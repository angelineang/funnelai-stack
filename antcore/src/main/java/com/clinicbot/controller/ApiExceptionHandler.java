package com.clinicbot.controller;

import com.clinicbot.service.KnowledgeQuotaException;
import com.clinicbot.service.PortalForbiddenException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.HashMap;
import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(KnowledgeQuotaException.class)
    public ResponseEntity<Map<String, Object>> quota(KnowledgeQuotaException ex) {
        return ResponseEntity.status(HttpStatus.PAYMENT_REQUIRED).body(message(ex.getMessage()));
    }

    @ExceptionHandler(PortalForbiddenException.class)
    public ResponseEntity<Map<String, Object>> forbidden(PortalForbiddenException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(message(ex.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> badRequest(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(message(ex.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, Object>> failed(IllegalStateException ex) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(message(ex.getMessage()));
    }

    private Map<String, Object> message(String text) {
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("message", text == null || text.trim().isEmpty() ? "Request failed" : text);
        return body;
    }
}
