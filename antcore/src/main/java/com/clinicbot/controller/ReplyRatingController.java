package com.clinicbot.controller;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.RouteScoreService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** Staff thumbs up or down on one bot reply in the company inbox. */
@RestController
@RequestMapping("/api")
public class ReplyRatingController {

    private final PortalAuthService portalAuthService;
    private final RouteScoreService routeScoreService;

    public ReplyRatingController(PortalAuthService portalAuthService, RouteScoreService routeScoreService) {
        this.portalAuthService = portalAuthService;
        this.routeScoreService = routeScoreService;
    }

    /** Body: id, rating ("up", "down", or "" to clear), optional reason ("model" or "knowledge"). */
    @PostMapping("/inbox/{tenantCode}/rate")
    public Map<String, Object> rate(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode, @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Object rawRating = body == null ? null : body.get("rating");
        Object rawReason = body == null ? null : body.get("reason");
        ChatLog saved = routeScoreService.rate(tenant, chatId(body == null ? null : body.get("id")),
                rawRating == null ? "" : String.valueOf(rawRating),
                rawReason == null ? null : String.valueOf(rawReason));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", saved.getId());
        out.put("rating", saved.getRating());
        out.put("ratingReason", saved.getRatingReason());
        return out;
    }

    private static Long chatId(Object raw) {
        if (raw instanceof Number) {
            return Long.valueOf(((Number) raw).longValue());
        }
        try {
            return raw == null ? null : Long.valueOf(String.valueOf(raw).trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Message not found");
        }
    }
}
