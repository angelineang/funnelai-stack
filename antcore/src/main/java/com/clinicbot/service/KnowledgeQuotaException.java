package com.clinicbot.service;

/**
 * Thrown when an admin save would store more knowledge than the included allowance.
 * Mapped to HTTP 402. The message is shown on the Knowledge tab.
 */
public class KnowledgeQuotaException extends RuntimeException {

    public KnowledgeQuotaException(String message) {
        super(message);
    }
}
