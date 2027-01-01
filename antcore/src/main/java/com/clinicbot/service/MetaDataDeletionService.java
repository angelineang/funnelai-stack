package com.clinicbot.service;

import com.clinicbot.config.ChannelProperties;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.MetaDataDeletionRequest;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.MetaDataDeletionRequestRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Meta data-deletion callback (App Review / platform requirement).
 *
 * Meta POSTs a signed_request: base64url(HMAC-SHA256 signature) + "." +
 * base64url(JSON payload with user_id). The signature is verified with the
 * existing META_APP_SECRET (ChannelProperties.facebookAppSecret) before
 * anything is recorded or deleted. Invalid signatures are rejected.
 *
 * Deletion behaviour, honestly scoped: leads whose stored channel id
 * (wa_user) exactly equals the Meta user_id on a Messenger/Instagram/
 * Facebook channel are permanently deleted through LeadDeletionService
 * (lead row, messages, bookings, payments and linked rows for that lead,
 * tenant-scoped; the company/tenant itself is never deleted). Meta's
 * app-scoped user_id does not always equal the Page-scoped PSID/IGSID we
 * store, so when nothing matches the request stays PENDING_MANUAL for
 * staff follow-up instead of claiming deletion that did not happen.
 */
@Service
public class MetaDataDeletionService {

    private static final Logger log = LoggerFactory.getLogger(MetaDataDeletionService.class);

    private final ChannelProperties properties;
    private final MetaDataDeletionRequestRepository requestRepository;
    private final LeadRepository leadRepository;
    private final TenantRepository tenantRepository;
    private final LeadDeletionService leadDeletionService;
    private final ObjectMapper objectMapper;

    public MetaDataDeletionService(ChannelProperties properties,
                                   MetaDataDeletionRequestRepository requestRepository,
                                   LeadRepository leadRepository,
                                   TenantRepository tenantRepository,
                                   LeadDeletionService leadDeletionService,
                                   ObjectMapper objectMapper) {
        this.properties = properties;
        this.requestRepository = requestRepository;
        this.leadRepository = leadRepository;
        this.tenantRepository = tenantRepository;
        this.leadDeletionService = leadDeletionService;
        this.objectMapper = objectMapper;
    }

    public static class InvalidSignedRequestException extends RuntimeException {
        public InvalidSignedRequestException(String message) {
            super(message);
        }
    }

    public static class NotConfiguredException extends RuntimeException {
        public NotConfiguredException(String message) {
            super(message);
        }
    }

    /** Verifies the signed_request, records it, deletes exact matches. */
    public MetaDataDeletionRequest handleCallback(String signedRequest) {
        String userId = verifyAndExtractUserId(signedRequest);

        MetaDataDeletionRequest request = new MetaDataDeletionRequest();
        request.setConfirmationCode(UUID.randomUUID().toString().replace("-", ""));
        request.setMetaUserId(userId);
        request.setStatus(MetaDataDeletionRequest.STATUS_PENDING);
        request = requestRepository.save(request);

        int deleted = 0;
        try {
            List<Lead> matches = leadRepository.findByWaUser(userId);
            for (Lead lead : matches) {
                if (!isMetaChannel(lead.getChannel())) {
                    continue;
                }
                Optional<Tenant> tenant = tenantRepository.findById(lead.getTenantId());
                if (!tenant.isPresent()) {
                    continue;
                }
                leadDeletionService.deleteLead(tenant.get(), lead.getId(), "meta-data-deletion");
                deleted++;
            }
        } catch (RuntimeException e) {
            log.warn("Meta data deletion {} failed during lead deletion: {}",
                    request.getConfirmationCode(), e.getMessage());
            request.setStatus(MetaDataDeletionRequest.STATUS_PENDING_MANUAL);
            request.setMatchedLeads(deleted);
            request.setDetail("Automatic deletion hit an error; staff follow-up required.");
            request.setUpdatedAt(Instant.now());
            return requestRepository.save(request);
        }

        request.setMatchedLeads(deleted);
        request.setUpdatedAt(Instant.now());
        if (deleted > 0) {
            request.setStatus(MetaDataDeletionRequest.STATUS_COMPLETED);
            request.setCompletedAt(Instant.now());
            request.setDetail("Deleted " + deleted + " matching channel record(s) and linked data.");
        } else {
            request.setStatus(MetaDataDeletionRequest.STATUS_PENDING_MANUAL);
            request.setDetail("No stored channel record matched this Meta user id; "
                    + "staff will verify and complete deletion manually.");
        }
        return requestRepository.save(request);
    }

    public Optional<MetaDataDeletionRequest> findByConfirmationCode(String code) {
        if (code == null || code.trim().isEmpty()) {
            return Optional.empty();
        }
        return requestRepository.findByConfirmationCode(code.trim());
    }

    String verifyAndExtractUserId(String signedRequest) {
        String secret = properties.getFacebookAppSecret();
        if (secret == null || secret.trim().isEmpty()) {
            throw new NotConfiguredException("META_APP_SECRET is not configured.");
        }
        if (signedRequest == null) {
            throw new InvalidSignedRequestException("Missing signed_request.");
        }
        String[] parts = signedRequest.trim().split("\\.", -1);
        if (parts.length != 2 || parts[0].isEmpty() || parts[1].isEmpty()) {
            throw new InvalidSignedRequestException("Malformed signed_request.");
        }
        byte[] signature;
        byte[] payloadBytes;
        try {
            signature = Base64.getUrlDecoder().decode(pad(parts[0]));
            payloadBytes = Base64.getUrlDecoder().decode(pad(parts[1]));
        } catch (IllegalArgumentException e) {
            throw new InvalidSignedRequestException("signed_request is not valid base64url.");
        }
        byte[] expected;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.trim().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            expected = mac.doFinal(parts[1].getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new NotConfiguredException("Could not verify signed_request signature.");
        }
        if (!MessageDigest.isEqual(expected, signature)) {
            throw new InvalidSignedRequestException("Invalid signed_request signature.");
        }
        JsonNode payload;
        try {
            payload = objectMapper.readTree(new String(payloadBytes, StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new InvalidSignedRequestException("signed_request payload is not valid JSON.");
        }
        String algorithm = payload.path("algorithm").asText("");
        if (!algorithm.isEmpty() && !"HMAC-SHA256".equalsIgnoreCase(algorithm)) {
            throw new InvalidSignedRequestException("Unsupported signed_request algorithm.");
        }
        String userId = payload.path("user_id").asText("");
        if (userId.trim().isEmpty()) {
            throw new InvalidSignedRequestException("signed_request has no user_id.");
        }
        return userId.trim();
    }

    private static String pad(String value) {
        int remainder = value.length() % 4;
        if (remainder == 0) {
            return value;
        }
        StringBuilder padded = new StringBuilder(value);
        for (int i = remainder; i < 4; i++) {
            padded.append('=');
        }
        return padded.toString();
    }

    private static boolean isMetaChannel(String channel) {
        if (channel == null) {
            return false;
        }
        String normalized = channel.trim().toLowerCase(Locale.ROOT);
        return normalized.contains("messenger")
                || normalized.contains("instagram")
                || normalized.contains("facebook");
    }
}
