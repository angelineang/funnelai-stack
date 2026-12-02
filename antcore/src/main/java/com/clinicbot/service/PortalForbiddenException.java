package com.clinicbot.service;

/** The signed-in company is missing or does not own this request. */
public class PortalForbiddenException extends RuntimeException {
    public PortalForbiddenException(String message) {
        super(message);
    }
}
